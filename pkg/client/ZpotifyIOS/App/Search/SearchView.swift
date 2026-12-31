import SwiftUI
import ZpotifyCore

@MainActor final class SearchViewModel: ObservableObject {
    @Published var query = ""; @Published var results: SearchResults?; @Published var history: [String] = []
    @Published var loading = false; @Published var error: String?; @Published var searched = ""
    let api: ZpotifyAPI
    init(api: ZpotifyAPI) { self.api = api }
    func loadHistory() async { let entries = (try? await api.listSearchHistory()) ?? []; var seen: Set<String> = []; history = Array(entries.map(\.query).filter { !$0.isEmpty && seen.insert($0).inserted }.prefix(10)) }
    func search() async {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines); guard !term.isEmpty else { results = nil; return }
        loading = true; defer { loading = false }
        do { let found = try await api.search(query: term, limit: 100); guard !Task.isCancelled, term == query.trimmingCharacters(in: .whitespacesAndNewlines) else { return }; results = found; searched = term; error = nil; try? await api.recordSearchQuery(term); await loadHistory() } catch { if !Task.isCancelled { self.error = error.localizedDescription } }
    }
}
struct SearchView: View {
    @EnvironmentObject private var container: AppContainer
    let route: (AppRoute) -> Void
    var body: some View { SearchContent(api: container.apiClient, route: route) }
}
struct SearchContent: View {
    @StateObject private var model: SearchViewModel
    @EnvironmentObject private var player: AudioPlayerManager
    @Environment(\.dismiss) private var dismiss
    @State private var filter = "All"
    let route: (AppRoute) -> Void
    init(api: ZpotifyAPI, route: @escaping (AppRoute) -> Void) {
        _model = StateObject(wrappedValue: SearchViewModel(api: api))
        self.route = route
    }
    var body: some View {
        VStack {
            HStack { Button { dismiss() } label: { Image(systemName: "chevron.left").frame(width: 40, height: 44) }; HStack { Image(systemName: "magnifyingglass"); TextField("Search", text: $model.query).submitLabel(.search).onSubmit { Task { await model.search() } }; if !model.query.isEmpty { Button { model.query = ""; model.results = nil } label: { Image(systemName: "xmark.circle.fill") } } }.padding(10).background(ZpotifyColor.surface, in: Capsule()) }
            ScrollView(.horizontal, showsIndicators: false) { HStack { ForEach(["All", "Tracks", "Artists", "Albums", "Playlists"], id: \.self) { item in Button(item) { filter = item }.padding(.horizontal, 15).padding(.vertical, 8).background(filter == item ? ZpotifyColor.accent : ZpotifyColor.surface, in: Capsule()) } } }
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if model.query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        Text("Recent searches").font(.headline)
                        ForEach(model.history, id: \.self) { term in Button(term) { model.query = term; Task { await model.search() } } }
                    } else if model.loading { ProgressView() }
                    else if let error = model.error { retry(error) { await model.search() } }
                    else if let results = model.results {
                        if results.isEmpty { Text("No results for \"\(model.searched)\"") }
                        if filter == "All" || filter == "Tracks" { if !results.tracks.isEmpty { Text("Tracks").font(.headline) }; ForEach(Array(results.tracks.enumerated()), id: \.element.id) { index, item in SongRow(song: item.song, fallback: nil, play: { player.selectTrack(tracks: results.tracks.map(\.song), index: index, sourceId: "search", fallbackCoverPath: nil) }) } }
                        if filter == "All" || filter == "Artists" { if !results.artists.isEmpty { Text("Artists").font(.headline) }; ForEach(results.artists) { artist in Text(artist.name).padding().frame(maxWidth: .infinity, alignment: .leading).background(ZpotifyColor.surface, in: RoundedRectangle(cornerRadius: 10)) } }
                        if filter == "All" || filter == "Albums" { if !results.albums.isEmpty { Text("Albums").font(.headline) }; LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())]) { ForEach(results.albums) { item in CollectionCard(item: item) { route(.album(uuid: item.uuid, trackId: nil)) } } } }
                        if filter == "All" || filter == "Playlists" { if !results.playlists.isEmpty { Text("Playlists").font(.headline) }; ForEach(results.playlists) { item in CollectionRow(item: item) { route(.playlist(uuid: item.uuid, trackId: nil)) } } }
                    }
                }.frame(maxWidth: .infinity, alignment: .leading).padding(.vertical)
            }
        }.padding(.horizontal).background(ZpotifyColor.base).toolbar(.hidden, for: .navigationBar)
            .task { await model.loadHistory() }
            .task(id: model.query) { let term = model.query.trimmingCharacters(in: .whitespacesAndNewlines); guard term.count >= 2 else { model.results = nil; model.error = nil; return }; try? await Task.sleep(nanoseconds: 350_000_000); if !Task.isCancelled { await model.search() } }
    }
}
