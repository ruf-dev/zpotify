import SwiftUI
import ZpotifyCore

@MainActor final class CollectionViewModel: ObservableObject {
    @Published var playlist: Playlist?
    @Published var songs: [Song] = []
    @Published var total: Int64?
    @Published var loading = false
    @Published var error: String?
    @Published var membership: Set<Int64>?
    @Published var membershipError: String?
    @Published var pending: Set<Int64> = []
    @Published var saved: Bool?
    @Published var saving = false
    private var offset: Int64 = 0
    private let api: ZpotifyAPI; private let session: SessionManager; let uuid: String
    init(api: ZpotifyAPI, session: SessionManager, uuid: String) { self.api = api; self.session = session; self.uuid = uuid }
    var hasMore: Bool { total == nil || offset < min(total ?? 0, 10000) }
    func load() async {
        do {
            let item = try await api.getPlaylist(uuid: uuid); playlist = item
            if let value = item.isSaved { saved = value } else { saved = (try? await api.listLibraryPlaylists().contains { $0.uuid == uuid }) }
        } catch { self.error = error.localizedDescription }
        await page(); await loadMembership()
    }
    func page() async {
        guard !loading && hasMore else { return }; loading = true; defer { loading = false }
        do {
            let page = try await api.listSongs(playlistId: uuid, offset: offset, limit: 100)
            total = page.total; offset += Int64(page.songs.count)
            var seen = Set(songs.map(\.id)); songs.append(contentsOf: page.songs.filter { seen.insert($0.id).inserted })
            if page.songs.isEmpty { total = offset }; error = nil
        } catch { self.error = error.localizedDescription }
    }
    func loadMembership() async {
        do { let user: UserProfile; if let current = session.currentUser { user = current } else { user = try await api.me() }; membership = Set(try await allSongs(api: api, playlistId: user.likedPlaylistId).map(\.id)); membershipError = nil } catch { membership = nil; membershipError = error.localizedDescription }
    }
    func toggleLike(_ song: Song) async {
        guard var ids = membership, !pending.contains(song.id), let user = session.currentUser else { return }
        let wasLiked = ids.contains(song.id); pending.insert(song.id)
        if wasLiked { ids.remove(song.id) } else { ids.insert(song.id) }; membership = ids
        do { if wasLiked { try await api.unlikeSong(likedPlaylistId: user.likedPlaylistId, songId: song.id) } else { try await api.likeSong(likedPlaylistId: user.likedPlaylistId, songId: song.id) } } catch { if var current = membership { if wasLiked { current.insert(song.id) } else { current.remove(song.id) }; membership = current }; self.error = error.localizedDescription }
        pending.remove(song.id)
    }
    func toggleSaved() async {
        guard !saving else { return }; saving = true; let old = saved ?? false; saved = !old
        do { if old { try await api.unfollowPlaylist(uuid: uuid) } else { try await api.followPlaylist(uuid: uuid) } } catch { saved = old; self.error = error.localizedDescription }; saving = false
    }
}
struct CollectionDetailView: View {
    @EnvironmentObject private var container: AppContainer
    let uuid: String; let trackId: Int64?; let isAlbumRoute: Bool; let route: (AppRoute) -> Void
    var body: some View { CollectionContent(api: container.apiClient, session: container.session, uuid: uuid, trackId: trackId, isAlbumRoute: isAlbumRoute, route: route) }
}
struct CollectionContent: View {
    @StateObject private var model: CollectionViewModel
    @EnvironmentObject private var container: AppContainer
    @EnvironmentObject private var player: AudioPlayerManager
    @Environment(\.dismiss) private var dismiss
    @State private var expandedDescription = false; @State private var highlight = false
    let trackId: Int64?; let isAlbumRoute: Bool; let route: (AppRoute) -> Void
    init(api: ZpotifyAPI, session: SessionManager, uuid: String, trackId: Int64?, isAlbumRoute: Bool, route: @escaping (AppRoute) -> Void) {
        _model = StateObject(wrappedValue: CollectionViewModel(api: api, session: session, uuid: uuid))
        self.trackId = trackId; self.isAlbumRoute = isAlbumRoute; self.route = route
    }
    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Button { dismiss() } label: { Image(systemName: "chevron.left").frame(width: 44, height: 44) }
                    if let item = model.playlist {
                        ArtworkView(coverURL: container.apiClient.resolveMediaURL(item.coverFilePath), seedKey: item.uuid).frame(maxWidth: 300).frame(maxWidth: .infinity)
                        Text(item.isAlbum ? (item.isSingle ? "Single" : "Album") : "Playlist").font(.caption).foregroundStyle(ZpotifyColor.secondaryText)
                        Text(item.name).font(.zpotify(size: 28, weight: .bold))
                        if item.isAlbum { Text(item.artists.map(\.name).joined(separator: ", ")) }
                        let count = model.total.map { Int($0) } ?? item.songCount ?? 0
                        Text("\(count) \(count == 1 ? "song" : "songs")" + (!model.hasMore ? " · \(model.songs.reduce(0) { $0 + $1.durationSec } / 60) min" : "")).font(.caption).foregroundStyle(ZpotifyColor.secondaryText)
                        HStack {
                            Button { player.selectTrack(tracks: model.songs, index: 0, sourceId: item.uuid, fallbackCoverPath: item.coverFilePath) } label: { Label("Play", systemImage: "play.fill").padding().background(ZpotifyColor.accent, in: Capsule()) }.disabled(model.songs.isEmpty)
                            if model.saved == true || (item.isPublic && !(item.canEdit == true && item.ownerUsername == container.session.currentUser?.username)) {
                                Button { Task { await model.toggleSaved() } } label: { Label(model.saved == true ? "Saved" : "Save", systemImage: model.saved == true ? "bookmark.fill" : "bookmark") }.disabled(model.saving)
                            }
                        }
                        if let description = item.playlistDescription, !description.isEmpty { Text(description).lineLimit(expandedDescription ? nil : 3); if description.count > 140 { Button(expandedDescription ? "Show less" : "Show more") { expandedDescription.toggle() } } }
                    } else if model.error == nil { ProgressView() }
                    if let error = model.error { retry(error) { if model.playlist == nil { await model.load() } else { await model.page() } } }
                    if let error = model.membershipError { retry("Likes unavailable: \(error)") { await model.loadMembership() } }
                    ForEach(Array(model.songs.enumerated()), id: \.element.id) { index, song in
                        SongRow(song: song, fallback: model.playlist?.coverFilePath, liked: model.pending.contains(song.id) ? nil : model.membership.map { $0.contains(song.id) }, like: { Task { await model.toggleLike(song) } }, downloadError: { model.error = $0 }, play: { player.selectTrack(tracks: model.songs, index: index, sourceId: model.uuid, fallbackCoverPath: model.playlist?.coverFilePath) })
                            .id("track-\(song.id)").background(highlight && song.id == trackId ? ZpotifyColor.accent.opacity(0.25) : .clear)
                            .onAppear { if index == model.songs.count - 1 && model.hasMore { Task { await model.page() } } }
                    }
                    if model.loading { ProgressView() }
                }.padding().padding(.bottom, 30)
            }
            .task {
                await model.load()
                if let item = model.playlist, item.isAlbum != isAlbumRoute { route(item.isAlbum ? .album(uuid: item.uuid, trackId: trackId) : .playlist(uuid: item.uuid, trackId: trackId)); return }
                if let trackId {
                    var attempts = 0
                    while !model.songs.contains(where: { $0.id == trackId }) && model.hasMore && attempts < 4 && model.error == nil { await model.page(); attempts += 1 }
                    if model.songs.contains(where: { $0.id == trackId }) { withAnimation { proxy.scrollTo("track-\(trackId)", anchor: .center); highlight = true }; try? await Task.sleep(nanoseconds: 1_600_000_000); highlight = false }
                }
            }
        }.background(ZpotifyColor.base).toolbar(.hidden, for: .navigationBar)
    }
}
