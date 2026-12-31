import SwiftUI
import ZpotifyCore

func displayTime(_ seconds: Double) -> String {
    let n = max(0, seconds.isFinite ? Int(seconds) : 0)
    return n >= 3600 ? String(format: "%d:%02d:%02d", n / 3600, n / 60 % 60, n % 60) : String(format: "%d:%02d", n / 60, n % 60)
}
struct MiniPlayerBar: View {
    @EnvironmentObject private var player: AudioPlayerManager
    let open: () -> Void
    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                if let song = player.currentSong {
                    ArtworkView(coverURL: player.coverURL, localCoverURL: player.localCoverURL, seedKey: song.idKey).frame(width: 40, height: 40)
                    VStack(alignment: .leading) { Text(song.title).foregroundStyle(player.isPlaying ? ZpotifyColor.accent : .white).lineLimit(1); Text(song.artists.map(\.name).joined(separator: ", ")).font(.caption).foregroundStyle(ZpotifyColor.secondaryText).lineLimit(1) }.frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle()).onTapGesture(perform: open)
                }
                Button { player.previous() } label: { Image(systemName: "backward.fill") }.accessibilityIdentifier("miniPrevious")
                Button { player.toggle() } label: { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").frame(width: 35, height: 44) }.accessibilityIdentifier("miniPlayToggle")
                Button { player.next() } label: { Image(systemName: "forward.fill") }.accessibilityIdentifier("miniNext")
            }.padding(.horizontal, 10).frame(height: 52)
            GeometryReader { geo in ZpotifyColor.accent.frame(width: geo.size.width * min(1, max(0, player.duration > 0 ? player.position / player.duration : 0))) }.frame(height: 2)
        }.background(ZpotifyColor.player).accessibilityIdentifier("miniPlayer")
    }
}
struct ExpandedPlayerSheet: View {
    @EnvironmentObject private var player: AudioPlayerManager
    @State private var drag: CGFloat = 0
    let close: () -> Void
    var body: some View {
        GeometryReader { geo in
            VStack(spacing: 16) {
                Capsule().fill(ZpotifyColor.secondaryText).frame(width: 40, height: 4).padding(.top, 10)
                HStack { Button(action: close) { Image(systemName: "chevron.down").frame(width: 44, height: 44) }; Spacer(); Text("Now playing").font(.caption); Spacer(); Color.clear.frame(width: 44, height: 44) }
                Spacer(minLength: 0)
                if let song = player.currentSong {
                    ArtworkView(coverURL: player.coverURL, localCoverURL: player.localCoverURL, seedKey: song.idKey).frame(maxWidth: min(geo.size.width - 64, geo.size.height * 0.43)).shadow(color: ZpotifyColor.accent.opacity(player.isPlaying ? 0.25 : 0), radius: 25)
                    VStack { Text(song.title).font(.zpotify(size: 22, weight: .bold)); Text(song.artists.map(\.name).joined(separator: ", ")).foregroundStyle(ZpotifyColor.secondaryText) }.lineLimit(2)
                }
                GeometryReader { bar in
                    ZStack(alignment: .leading) {
                        Capsule().fill(ZpotifyColor.surface)
                        Capsule().fill(ZpotifyColor.disabled).frame(width: bar.size.width * min(1, player.duration > 0 ? player.buffered / player.duration : 0))
                        Capsule().fill(ZpotifyColor.accent).frame(width: bar.size.width * min(1, player.duration > 0 ? player.position / player.duration : 0))
                    }.contentShape(Rectangle()).gesture(DragGesture(minimumDistance: 0).onEnded { player.seek(fraction: Double($0.location.x / max(1, bar.size.width))) })
                }.frame(height: 8)
                HStack { Text(displayTime(player.position)); Spacer(); Text(displayTime(player.duration)) }.font(.caption).foregroundStyle(ZpotifyColor.secondaryText)
                HStack(spacing: 55) {
                    Button { player.previous() } label: { Image(systemName: "backward.fill") }
                    Button { player.toggle() } label: { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.title2).frame(width: 64, height: 64).background(ZpotifyColor.accent, in: Circle()) }
                    Button { player.next() } label: { Image(systemName: "forward.fill") }
                }.font(.title2)
                if let error = player.playbackError { Text("\(error) Tap play to retry.").foregroundStyle(ZpotifyColor.error).font(.caption) }
                Spacer(minLength: 0)
            }.padding(.horizontal, 24).frame(maxWidth: .infinity, maxHeight: .infinity).background(ZpotifyColor.base)
                .offset(y: max(0, drag)).gesture(DragGesture().onChanged { drag = max(0, $0.translation.height) }.onEnded { value in if value.translation.height > 120 || value.predictedEndTranslation.height > 220 { close() }; withAnimation(.interactiveSpring()) { drag = 0 } })
        }
    }
}
