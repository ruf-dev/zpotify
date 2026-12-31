import SwiftUI
import ZpotifyCore

enum AppRoute: Hashable { case playlist(uuid: String, trackId: Int64?); case album(uuid: String, trackId: Int64?); case search; case downloads }
struct RootView: View {
    @EnvironmentObject private var session: SessionManager
    @EnvironmentObject private var player: AudioPlayerManager
    @State private var path: [AppRoute] = []
    @State private var expanded = false
    @State private var noticeDismissed = false
    var body: some View {
        ZStack(alignment: .top) {
            ZpotifyColor.base.ignoresSafeArea()
            if session.isRestoring { ZpotifyLogo().frame(width: 92) }
            else if !session.isAuthenticated { LoginFlowView() }
            else {
                GeometryReader { geo in
                    ZStack(alignment: .bottom) {
                        VStack(spacing: 0) {
                            NavigationStack(path: $path) {
                                HomeView(route: { path.append($0) })
                                    .navigationDestination(for: AppRoute.self) { route in
                                        switch route {
                                        case let .playlist(uuid, trackId): CollectionDetailView(uuid: uuid, trackId: trackId, isAlbumRoute: false, route: correct)
                                        case let .album(uuid, trackId): CollectionDetailView(uuid: uuid, trackId: trackId, isAlbumRoute: true, route: correct)
                                        case .search: SearchView(route: { path.append($0) })
                                        case .downloads: DownloadsView()
                                        }
                                    }
                            }
                            if player.currentSong != nil { MiniPlayerBar { withAnimation { expanded = true } } }
                            SessionBottomBarView(home: { path.removeAll(); expanded = false }, search: { path.append(.search); expanded = false }, downloads: { path.append(.downloads); expanded = false })
                        }
                        if expanded && player.currentSong != nil {
                            ExpandedPlayerSheet { withAnimation { expanded = false } }
                                .padding(.bottom, 54 + geo.safeAreaInsets.bottom)
                                .transition(.move(edge: .bottom).combined(with: .opacity))
                        }
                    }
                }
            }
            if let notice = session.sessionNotice, !noticeDismissed {
                HStack { Text(notice); Spacer(); Button { noticeDismissed = true } label: { Image(systemName: "xmark") } }
                    .padding().background(ZpotifyColor.error).clipShape(RoundedRectangle(cornerRadius: 12)).padding()
            }
        }
        .foregroundStyle(ZpotifyColor.primaryText).preferredColorScheme(.dark)
        .onChange(of: session.isAuthenticated) { _, authenticated in
            if !authenticated { player.stopAndClear(); path.removeAll(); expanded = false }
        }
        .onChange(of: session.sessionNotice) { _, _ in noticeDismissed = false }
    }
    private func correct(_ route: AppRoute) { if !path.isEmpty { path[path.count - 1] = route } }
}
struct SessionBottomBarView: View {
    @EnvironmentObject private var session: SessionManager
    @State private var settings = false
    let home: () -> Void; let search: () -> Void; let downloads: () -> Void
    var body: some View {
        HStack {
            Button(action: home) { ZpotifyLogo().frame(width: 34, height: 34) }.accessibilityIdentifier("homeBrand")
            Spacer()
            Button(action: search) { Image(systemName: "magnifyingglass").frame(width: 44, height: 44) }.accessibilityIdentifier("searchButton")
            Menu {
                Button("Downloads", action: downloads).accessibilityIdentifier("downloadsMenuItem")
                Button("Server settings") { settings = true }
                Button("Logout", role: .destructive) { Task { await session.logout() } }
            } label: {
                ZStack {
                    Circle().fill(ZpotifyColor.surface)
                    if let url = URL(string: session.currentUser?.pictureUrl ?? "") {
                        AsyncImage(url: url) { image in image.resizable().scaledToFill() } placeholder: { avatar }
                    } else { avatar }
                }.frame(width: 36, height: 36).clipShape(Circle())
            }.accessibilityIdentifier("userMenu")
        }.padding(.horizontal, 18).frame(height: 54).background(ZpotifyColor.secondary)
            .sheet(isPresented: $settings) { ServerSettingsView() }
    }
    private var avatar: some View { Text(String(session.currentUser?.username.prefix(1) ?? "?").uppercased()).font(.headline) }
}
