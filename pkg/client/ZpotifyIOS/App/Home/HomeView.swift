import SwiftUI
import ZpotifyCore

enum LoadState<T> { case loading, content(T), error(String) }
@MainActor final class HomeViewModel: ObservableObject {
    @Published var songs: LoadState<[Song]> = .loading
    @Published var library: LoadState<[Playlist]> = .loading
    @Published var error: String?
    let api: ZpotifyAPI; let session: SessionManager
    init(api: ZpotifyAPI, session: SessionManager) { self.api = api; self.session = session }
    func loadSongs() async {
        songs = .loading
        do { let user: UserProfile; if let current = session.currentUser { user = current } else { user = try await api.me() }; songs = .content(try await allSongs(api: api, playlistId: user.likedPlaylistId)) } catch { songs = .error(error.localizedDescription) }
    }
    func loadLibrary() async { library = .loading; do { library = .content(try await api.listLibraryPlaylists()) } catch { library = .error(error.localizedDescription) } }
    func unlike(_ song: Song) async {
        guard case var .content(items) = songs, let index = items.firstIndex(where: { $0.id == song.id }), let user = session.currentUser else { return }
        items.remove(at: index); withAnimation { songs = .content(items) }
        do { try await api.unlikeSong(likedPlaylistId: user.likedPlaylistId, songId: song.id) } catch { if case var .content(current) = songs { current.insert(song, at: min(index, current.count)); withAnimation { songs = .content(current) } }; self.error = error.localizedDescription }
    }
}
func allSongs(api: ZpotifyAPI, playlistId: String) async throws -> [Song] {
    var songs: [Song] = []; var offset: Int64 = 0
    while offset < 10000 {
        let page = try await api.listSongs(playlistId: playlistId, offset: offset, limit: 100)
        songs.append(contentsOf: page.songs); offset += Int64(page.songs.count)
        if page.songs.isEmpty || offset >= page.total { break }
    }
    return songs
}
struct HomeView: View {
    @EnvironmentObject private var container: AppContainer
    let route: (AppRoute) -> Void
    var body: some View { HomeContent(api: container.apiClient, session: container.session, route: route) }
}
struct HomeContent: View {
    @StateObject private var model: HomeViewModel
    @EnvironmentObject private var player: AudioPlayerManager
    let route: (AppRoute) -> Void
    init(api: ZpotifyAPI, session: SessionManager, route: @escaping (AppRoute) -> Void) {
        _model = StateObject(wrappedValue: HomeViewModel(api: api, session: session))
        self.route = route
    }
    var body: some View {
        VStack {
            Text("favorites").font(.zpotify(size: 14, weight: .bold)).padding(.horizontal, 24).padding(.vertical, 10).background(ZpotifyColor.surface, in: Capsule())
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    if let error = model.error { HStack { Text(error); Spacer(); Button("Dismiss") { model.error = nil } }.foregroundStyle(ZpotifyColor.error) }
                    Text("Liked Albums").font(.title3.bold())
                    librarySection(albums: true)
                    Text("Liked Songs").font(.title3.bold())
                    switch model.songs {
                    case .loading: ProgressView()
                    case .error(let error): retry(error) { await model.loadSongs() }
                    case .content(let songs):
                        if songs.isEmpty { Text("No liked songs yet.").foregroundStyle(ZpotifyColor.secondaryText) }
                        ForEach(Array(songs.enumerated()), id: \.element.id) { index, song in
                            SongRow(song: song, fallback: nil, liked: true, like: { Task { await model.unlike(song) } }, downloadError: { model.error = $0 }, play: { modelPlayerSelect(songs, index) })
                        }
                    }
                    Text("Saved Playlists").font(.title3.bold())
                    librarySection(albums: false)
                }.padding().frame(maxWidth: .infinity, alignment: .leading)
            }.background(ZpotifyColor.card, in: RoundedRectangle(cornerRadius: 20)).overlay(RoundedRectangle(cornerRadius: 20).stroke(ZpotifyColor.border))
        }.padding(.horizontal, 12).background(ZpotifyColor.base).toolbar(.hidden, for: .navigationBar)
            .task { async let a: Void = model.loadSongs(); async let b: Void = model.loadLibrary(); _ = await (a, b) }
    }
    private func modelPlayerSelect(_ songs: [Song], _ index: Int) { player.selectTrack(tracks: songs, index: index, sourceId: "favorites", fallbackCoverPath: nil) }
    @ViewBuilder private func librarySection(albums: Bool) -> some View {
        switch model.library {
        case .loading: ProgressView()
        case .error(let error): retry(error) { await model.loadLibrary() }
        case .content(let library):
            let items = library.filter { $0.isAlbum == albums }
            if items.isEmpty { Text(albums ? "No liked albums yet." : "No saved playlists yet.").foregroundStyle(ZpotifyColor.secondaryText) }
            if albums { LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())]) { ForEach(items) { item in CollectionCard(item: item) { route(.album(uuid: item.uuid, trackId: nil)) } } } }
            else { ForEach(items) { item in CollectionRow(item: item) { route(.playlist(uuid: item.uuid, trackId: nil)) } } }
        }
    }
}
struct CollectionCard: View {
    @EnvironmentObject private var container: AppContainer
    let item: Playlist; let action: () -> Void
    var body: some View { Button(action: action) { VStack(alignment: .leading) { ArtworkView(coverURL: container.apiClient.resolveMediaURL(item.coverFilePath), seedKey: item.uuid); Text(item.name).lineLimit(1).bold(); Text(item.artists.map(\.name).joined(separator: ", ")).font(.caption).foregroundStyle(ZpotifyColor.secondaryText).lineLimit(1) } }.buttonStyle(.plain) }
}
struct CollectionRow: View {
    @EnvironmentObject private var container: AppContainer
    let item: Playlist; let action: () -> Void
    var body: some View { Button(action: action) { HStack { ArtworkView(coverURL: container.apiClient.resolveMediaURL(item.coverFilePath), seedKey: item.uuid).frame(width: 64, height: 64); VStack(alignment: .leading) { Text(item.name).bold(); Text(item.playlistDescription ?? "\(item.songCount ?? 0) songs").font(.caption).foregroundStyle(ZpotifyColor.secondaryText).lineLimit(1) }; Spacer(); Image(systemName: "chevron.right") } }.buttonStyle(.plain) }
}
struct SongRow: View {
    @EnvironmentObject private var container: AppContainer
    @EnvironmentObject private var downloads: DownloadManager
    @EnvironmentObject private var player: AudioPlayerManager
    let song: Song; let fallback: String?; var liked: Bool? = nil; var like: (() -> Void)? = nil; var downloadError: ((String) -> Void)? = nil; let play: () -> Void
    var body: some View {
        HStack(spacing: 8) {
            Button(action: play) { HStack { ArtworkView(coverURL: container.apiClient.resolveMediaURL(song.coverFilePath ?? fallback), localCoverURL: downloads.localCoverURL(for: song.id), seedKey: song.idKey).frame(width: 48, height: 48); VStack(alignment: .leading) { Text(song.title).foregroundStyle(player.currentSong?.id == song.id ? ZpotifyColor.accent : .white).lineLimit(1); Text(song.artists.map(\.name).joined(separator: ", ")).font(.caption).foregroundStyle(ZpotifyColor.secondaryText).lineLimit(1) }; Spacer(); Text(displayTime(Double(song.durationSec))).font(.caption).foregroundStyle(ZpotifyColor.secondaryText) } }.buttonStyle(.plain)
            Button { Task { do { try await downloads.download(song: song, sourcePlaylistName: nil) } catch { downloadError?(error.localizedDescription) } } } label: { if downloads.activeIds.contains(song.id) { ProgressView() } else { Image(systemName: downloads.localFileURL(for: song.id) == nil ? "arrow.down.circle" : "checkmark.circle.fill") } }.frame(width: 36, height: 44)
            if let like { Button(action: like) { Image(systemName: liked == true ? "heart.fill" : "heart").foregroundStyle(ZpotifyColor.accent) }.frame(width: 36, height: 44).disabled(liked == nil) }
        }
    }
}
func retry(_ error: String, action: @escaping () async -> Void) -> some View { VStack(alignment: .leading) { Text(error).foregroundStyle(ZpotifyColor.error); Button("Retry") { Task { await action() } }.foregroundStyle(ZpotifyColor.accent) } }
