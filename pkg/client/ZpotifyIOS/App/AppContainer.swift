import SwiftUI
import ZpotifyCore

@MainActor final class AppContainer: ObservableObject {
    let serverStore: UserDefaultsServerConfigStore
    let tokenStore: UserDefaultsTokenStore
    let apiClient: ZpotifyAPIClient
    let session: SessionManager
    let downloads: DownloadManager
    let player: AudioPlayerManager
    init() {
        let server = UserDefaultsServerConfigStore(); let tokens = UserDefaultsTokenStore()
        let api = ZpotifyAPIClient(serverStore: server, tokenStore: tokens)
        let downloads = DownloadManager(api: api)
        serverStore = server; tokenStore = tokens; apiClient = api
        session = SessionManager(api: api, tokenStore: tokens); self.downloads = downloads
        player = AudioPlayerManager(api: api, downloads: downloads)
    }
}
