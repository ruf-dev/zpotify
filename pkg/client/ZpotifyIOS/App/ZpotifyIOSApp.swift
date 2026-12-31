import SwiftUI
import ZpotifyCore

@main struct ZpotifyIOSApp: App {
    @StateObject private var container = AppContainer()
    var body: some Scene {
        WindowGroup {
            RootView().environmentObject(container).environmentObject(container.session)
                .environmentObject(container.player).environmentObject(container.downloads)
                .task { await container.session.restore() }
                .onChange(of: container.session.isAuthenticated) { _, authenticated in
                    if authenticated { container.player.restorePausedIfNeeded() }
                }
        }
    }
}
