import AVFoundation
import MediaPlayer
import SwiftUI
import UIKit
import ZpotifyCore

@MainActor final class AudioPlayerManager: ObservableObject {
    @Published private(set) var currentSong: Song?
    @Published private(set) var isPlaying = false
    @Published private(set) var position: Double = 0
    @Published private(set) var duration: Double = 0
    @Published private(set) var buffered: Double = 0
    @Published private(set) var playbackError: String?
    private let api: ZpotifyAPI
    private let downloads: DownloadManager
    private let store = PlayerStateStore()
    private let player = AVPlayer()
    private var queue: PlayerQueue?
    private var timeObserver: Any?
    private var notificationObservers: [NSObjectProtocol] = []
    private var statusObservation: NSKeyValueObservation?
    private var remoteTargets: [(MPRemoteCommand, Any)] = []
    private var artwork: MPMediaItemArtwork?
    private var artworkSongId: Int64?
    private var artworkTask: Task<Void, Never>?
    private var restored = false
    var coverURL: URL? { api.resolveMediaURL(currentSong?.coverFilePath ?? queue?.fallbackCoverPath) }
    var localCoverURL: URL? { currentSong.flatMap { downloads.localCoverURL(for: $0.id) } }
    init(api: ZpotifyAPI, downloads: DownloadManager) {
        self.api = api; self.downloads = downloads
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(seconds: 1, preferredTimescale: 600), queue: .main) { [weak self] time in
            Task { @MainActor in self?.updateTime(time) }
        }
        let center = NotificationCenter.default
        notificationObservers.append(center.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: nil, queue: .main) { [weak self] note in
            Task { @MainActor in guard let self, (note.object as? AVPlayerItem) === self.player.currentItem else { return }; self.next() }
        })
        notificationObservers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            Task { @MainActor in self?.handleInterruption(note) }
        })
        notificationObservers.append(center.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            Task { @MainActor in self?.handleRouteChange(note) }
        })
        let commands = MPRemoteCommandCenter.shared()
        commands.playCommand.isEnabled = true
        commands.pauseCommand.isEnabled = true
        commands.nextTrackCommand.isEnabled = true
        commands.previousTrackCommand.isEnabled = true
        commands.changePlaybackPositionCommand.isEnabled = true
        remoteTargets.append((commands.playCommand, commands.playCommand.addTarget { [weak self] _ in Task { @MainActor in self?.play() }; return .success }))
        remoteTargets.append((commands.pauseCommand, commands.pauseCommand.addTarget { [weak self] _ in Task { @MainActor in self?.pause() }; return .success }))
        remoteTargets.append((commands.nextTrackCommand, commands.nextTrackCommand.addTarget { [weak self] _ in Task { @MainActor in self?.next() }; return .success }))
        remoteTargets.append((commands.previousTrackCommand, commands.previousTrackCommand.addTarget { [weak self] _ in Task { @MainActor in self?.previous() }; return .success }))
        remoteTargets.append((commands.changePlaybackPositionCommand, commands.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let change = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            Task { @MainActor in self?.seek(toSeconds: change.positionTime) }
            return .success
        }))
    }
    deinit {
        artworkTask?.cancel()
        if let timeObserver { player.removeTimeObserver(timeObserver) }
        for observer in notificationObservers { NotificationCenter.default.removeObserver(observer) }
        for (command, target) in remoteTargets { command.removeTarget(target) }
    }
    func selectTrack(tracks: [Song], index: Int, sourceId: String, fallbackCoverPath: String?) {
        guard tracks.indices.contains(index) else { return }
        if currentSong?.id == tracks[index].id && queue?.sourceId == sourceId { toggle(); return }
        queue = PlayerQueue(tracks: tracks, startIndex: index, sourceId: sourceId, fallbackCoverPath: fallbackCoverPath)
        load(play: true, position: 0)
    }
    func restorePausedIfNeeded() {
        guard !restored else { return }; restored = true
        guard let state = store.load() else { return }
        queue = PlayerQueue(tracks: state.tracks, startIndex: state.index, sourceId: state.sourceId, fallbackCoverPath: state.fallbackCoverPath)
        load(play: false, position: Double(state.positionMs) / 1000)
    }
    private func load(play shouldPlay: Bool, position: Double) {
        guard let song = queue?.current else { return }; currentSong = song; playbackError = nil
        artworkTask?.cancel(); artwork = nil; artworkSongId = nil; loadArtwork(for: song)
        guard let url = downloads.localFileURL(for: song.id) ?? api.resolveMediaURL(song.filePath) else { playbackError = "Audio is unavailable."; isPlaying = false; updateNowPlaying(); return }
        let item = AVPlayerItem(url: url); player.replaceCurrentItem(with: item)
        statusObservation = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            if item.status == .failed { Task { @MainActor in self?.playbackError = item.error?.localizedDescription ?? "Playback failed."; self?.isPlaying = false } }
        }
        duration = Double(song.durationSec); self.position = position; buffered = 0
        player.seek(to: CMTime(seconds: position, preferredTimescale: 600))
        if shouldPlay { play() } else { pause() }; updateNowPlaying(); persist()
    }
    func toggle() { isPlaying ? pause() : play() }
    func play() {
        guard currentSong != nil else { return }
        if player.currentItem?.status == .failed { load(play: true, position: position); return }
        do { try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default); try AVAudioSession.sharedInstance().setActive(true) } catch { playbackError = error.localizedDescription; return }
        player.play(); isPlaying = true; updateNowPlaying()
    }
    func pause() { player.pause(); isPlaying = false; persist(); updateNowPlaying() }
    func next() { guard var q = queue, q.moveNext() else { pause(); return }; queue = q; load(play: true, position: 0) }
    func previous() { if position > 3 { seek(toSeconds: 0); return }; guard var q = queue, q.movePrevious() else { seek(toSeconds: 0); return }; queue = q; load(play: true, position: 0) }
    func seek(fraction: Double) { guard duration > 0 else { return }; seek(toSeconds: min(max(fraction, 0), 1) * duration) }
    func seek(toSeconds seconds: Double) {
        guard currentSong != nil else { return }
        let clamped = duration > 0 ? min(max(seconds, 0), duration) : max(seconds, 0)
        position = clamped; player.seek(to: CMTime(seconds: clamped, preferredTimescale: 600)); persist(); updateNowPlaying()
    }
    func stopAndClear() {
        artworkTask?.cancel(); artwork = nil; artworkSongId = nil
        player.pause(); player.replaceCurrentItem(with: nil); statusObservation = nil; queue = nil; currentSong = nil; isPlaying = false; position = 0; duration = 0; buffered = 0; playbackError = nil; store.clear(); restored = false
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
    private func handleInterruption(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt, let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        switch type {
        case .began: pause()
        case .ended:
            let options = (note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt).map { AVAudioSession.InterruptionOptions(rawValue: $0) } ?? []
            if options.contains(.shouldResume) { play() }
        @unknown default: break
        }
    }
    private func handleRouteChange(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt, AVAudioSession.RouteChangeReason(rawValue: raw) == .oldDeviceUnavailable else { return }
        pause()
    }
    private func loadArtwork(for song: Song) {
        let local = localCoverURL; let remote = coverURL
        guard let source = local ?? remote else { return }
        artworkTask = Task { [weak self] in
            let data: Data?
            if source.isFileURL { data = try? Data(contentsOf: source) }
            else { let result = try? await URLSession.shared.data(from: source); data = result?.0 }
            guard !Task.isCancelled, let data, let image = UIImage(data: data) else { return }
            guard let self, self.currentSong?.id == song.id else { return }
            self.artwork = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            self.artworkSongId = song.id
            self.updateNowPlaying()
        }
    }
    private func updateTime(_ time: CMTime) {
        guard currentSong != nil else { return }; let value = time.seconds; if value.isFinite { position = value }
        if let item = player.currentItem { let d = item.duration.seconds; if d.isFinite && d > 0 { duration = d }; if let range = item.loadedTimeRanges.first?.timeRangeValue { buffered = CMTimeGetSeconds(CMTimeRangeGetEnd(range)) } }
        persist(); updateNowPlaying()
    }
    private func persist() { guard let q = queue else { return }; store.save(PlayerPersistenceState(tracks: q.tracks, index: q.index, positionMs: Int64(max(0, position) * 1000), sourceId: q.sourceId, fallbackCoverPath: q.fallbackCoverPath)) }
    private func updateNowPlaying() {
        guard let song = currentSong else { return }
        var info: [String: Any] = [MPMediaItemPropertyTitle: song.title, MPMediaItemPropertyArtist: song.artists.map(\.name).joined(separator: ", "), MPMediaItemPropertyPlaybackDuration: duration, MPNowPlayingInfoPropertyElapsedPlaybackTime: position, MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1 : 0]
        if artworkSongId == song.id, let artwork { info[MPMediaItemPropertyArtwork] = artwork }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}
