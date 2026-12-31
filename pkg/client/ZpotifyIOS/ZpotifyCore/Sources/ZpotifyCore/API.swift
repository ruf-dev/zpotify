import Foundation

public protocol ZpotifyAPI: AnyObject {
    func getAuthMethods() async throws -> AuthMethodsInfo
    func loginPassword(login: String, password: String) async throws -> AuthTokens
    func loginTelegram(idToken: String) async throws -> AuthTokens
    func refreshToken(_ refreshToken: String) async throws -> AuthTokens
    func logout() async throws
    func me() async throws -> UserProfile
    func listLibraryPlaylists() async throws -> [Playlist]
    func getPlaylist(uuid: String) async throws -> Playlist
    func listSongs(playlistId: String, offset: Int64, limit: Int64) async throws -> PlaylistSongPage
    func followPlaylist(uuid: String) async throws
    func unfollowPlaylist(uuid: String) async throws
    func likeSong(likedPlaylistId: String, songId: Int64) async throws
    func unlikeSong(likedPlaylistId: String, songId: Int64) async throws
    func search(query: String, limit: Int64) async throws -> SearchResults
    func recordSearchQuery(_ query: String) async throws
    func listSearchHistory() async throws -> [SearchHistoryItem]
    func resolveMediaURL(_ path: String?) -> URL?
    func testConnection(to server: ServerConfig) async throws -> AuthMethodsInfo
}
private struct FlexibleInt: Decodable { let value: Int64; init(from decoder: Decoder) throws { let c = try decoder.singleValueContainer(); if let n = try? c.decode(Int64.self) { value = n } else { let s = try c.decode(String.self); guard let n = Int64(s) else { throw DecodingError.dataCorruptedError(in: c, debugDescription: "Invalid integer") }; value = n } } }
private extension String { var nonempty: String? { isEmpty ? nil : self } }
private struct WireArtist: Decodable { let uuid: String; let name: String; let avatarFilePath: String?; var model: Artist { Artist(uuid: uuid, name: name) } }
private struct WireSong: Decodable {
    let id: FlexibleInt; let title: String; let artists: [WireArtist]?; let durationSec: Int?; let filePath: String?; let fileId: FlexibleInt?; let coverFilePath: String?
    var model: Song { Song(id: id.value, title: title, artists: (artists ?? []).map(\.model), durationSec: durationSec ?? 0, filePath: filePath ?? "", fileId: fileId?.value ?? 0, coverFilePath: coverFilePath?.nonempty) }
}
private struct WirePlaylist: Decodable {
    let uuid: String; let name: String; let artists: [WireArtist]?; let description: String?; let songCount: FlexibleInt?; let coverFilePath: String?; let year: Int?; let kind: String?; let isPublic: Bool?; let canEdit: Bool?; let isSaved: Bool?; let ownerUsername: String?
    enum CodingKeys: String, CodingKey { case uuid, name, artists, description, songCount, coverFilePath, year, kind, isPublic, canEdit, isSaved, ownerUsername }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        uuid = try c.decode(String.self, forKey: .uuid); name = try c.decode(String.self, forKey: .name); artists = try c.decodeIfPresent([WireArtist].self, forKey: .artists); description = try c.decodeIfPresent(String.self, forKey: .description); songCount = try c.decodeIfPresent(FlexibleInt.self, forKey: .songCount); coverFilePath = try c.decodeIfPresent(String.self, forKey: .coverFilePath); year = try c.decodeIfPresent(Int.self, forKey: .year)
        if let s = try? c.decode(String.self, forKey: .kind) { kind = s } else if let n = try? c.decode(Int.self, forKey: .kind) { kind = n == 2 ? "PLAYLIST_KIND_SINGLE" : n == 1 ? "PLAYLIST_KIND_PLAYLIST" : nil } else { kind = nil }
        isPublic = try c.decodeIfPresent(Bool.self, forKey: .isPublic); canEdit = try c.decodeIfPresent(Bool.self, forKey: .canEdit); isSaved = try c.decodeIfPresent(Bool.self, forKey: .isSaved); ownerUsername = try c.decodeIfPresent(String.self, forKey: .ownerUsername)
    }
    var model: Playlist { Playlist(uuid: uuid, name: name, artists: (artists ?? []).map(\.model), playlistDescription: description, songCount: songCount.flatMap { Int(exactly: $0.value) }, coverFilePath: coverFilePath?.nonempty, year: year, kind: kind, isPublic: isPublic ?? false, canEdit: canEdit, isSaved: isSaved, ownerUsername: ownerUsername) }
}
private struct Methods: Decodable { let authMethods: [String]?; let telegramBotId: String?; var model: AuthMethodsInfo { AuthMethodsInfo(telegramBotId: telegramBotId, authMethodRawNames: authMethods ?? []) } }
private struct AuthResponse: Decodable { let authData: AuthTokens }
private struct MeResponse: Decodable { struct User: Decodable { let username: String; let pictureUrl: String?; let likedPlaylistId: String }; let userData: User }
private struct PlaylistsResponse: Decodable { let playlists: [WirePlaylist]?; let total: FlexibleInt? }
private struct PlaylistResponse: Decodable { let playlist: WirePlaylist }
private struct SongsResponse: Decodable { let songs: [WireSong]?; let total: FlexibleInt? }
private struct SearchResponse: Decodable {
    struct Container: Decodable { let uuid: String?; let name: String?; let isAlbum: Bool? }
    struct Track: Decodable { let song: WireSong; let containerPlaylist: Container? }
    struct ArtistItem: Decodable { let artist: WireArtist }
    struct PlaylistItem: Decodable { let playlist: WirePlaylist }
    let tracks: [Track]?; let artists: [ArtistItem]?; let albums: [PlaylistItem]?; let playlists: [PlaylistItem]?
    var model: SearchResults { SearchResults(tracks: (tracks ?? []).map { SearchTrackResult(song: $0.song.model, containerUuid: $0.containerPlaylist?.uuid, containerName: $0.containerPlaylist?.name, isAlbumContainer: $0.containerPlaylist?.isAlbum ?? false) }, artists: (artists ?? []).map { SearchArtistResult(uuid: $0.artist.uuid, name: $0.artist.name, avatarFilePath: $0.artist.avatarFilePath?.nonempty) }, albums: (albums ?? []).map { $0.playlist.model }, playlists: (playlists ?? []).map { $0.playlist.model }) }
}
private struct HistoryResponse: Decodable { struct Entry: Decodable { let query: String?; let findingType: String?; let findingId: String?; let findingName: String?; let findingCoverUrl: String? }; let entries: [Entry]? }
private struct GatewayError: Decodable { let code: Int; let message: String? }
private actor RefreshCoordinator {
    private var task: Task<AuthTokens, Error>?
    func run(_ operation: @escaping () async throws -> AuthTokens) async throws -> AuthTokens {
        if let task = task { return try await task.value }
        let task = Task { try await operation() }; self.task = task
        do { let value = try await task.value; self.task = nil; return value } catch { self.task = nil; throw error }
    }
}
public final class ZpotifyAPIClient: ZpotifyAPI {
    private let serverStore: ServerConfigStoring; private let tokenStore: TokenStore; private let session: URLSession; private let refresh = RefreshCoordinator()
    public var onSessionInvalidated: (() -> Void)?
    public init(serverStore: ServerConfigStoring, tokenStore: TokenStore, urlSession: URLSession = .shared) { self.serverStore = serverStore; self.tokenStore = tokenStore; session = urlSession }
    private func request(_ path: String, body: [String: Any]? = nil, authenticated: Bool = true, server: ServerConfig? = nil, timeout: TimeInterval = 15) async throws -> Data {
        let origin = (server ?? serverStore.current).origin
        guard let url = URL(string: origin + path) else { throw ZpotifyAPIError.invalidAddress }
        var req = URLRequest(url: url, timeoutInterval: timeout); req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let body = body { req.httpMethod = "POST"; req.httpBody = try JSONSerialization.data(withJSONObject: body) }
        let token = authenticated ? tokenStore.loadTokens()?.accessToken : nil
        if let token = token { req.setValue(token, forHTTPHeaderField: "Authorization") }
        do { return try await execute(req) } catch ZpotifyAPIError.unauthenticated where authenticated {
            do {
                let refreshed = try await refresh.run { [self] in
                    if let current = tokenStore.loadTokens(), current.accessToken != token, !current.accessToken.isEmpty { return current }
                    guard let current = tokenStore.loadTokens(), !current.refreshToken.isEmpty else { throw ZpotifyAPIError.unauthenticated }
                    let result = try await refreshToken(current.refreshToken); tokenStore.saveTokens(result); return result
                }
                req.setValue(refreshed.accessToken, forHTTPHeaderField: "Authorization")
                return try await execute(req)
            } catch ZpotifyAPIError.unauthenticated {
                tokenStore.saveTokens(nil); Task { @MainActor [weak self] in self?.onSessionInvalidated?() }; throw ZpotifyAPIError.unauthenticated
            }
        }
    }
    private func execute(_ request: URLRequest) async throws -> Data {
        let data: Data; let response: URLResponse
        do { (data, response) = try await session.data(for: request) } catch { throw ZpotifyAPIError.networkError(error.localizedDescription) }
        guard let http = response as? HTTPURLResponse else { throw ZpotifyAPIError.networkError("Invalid HTTP response") }
        let gateway = try? JSONDecoder().decode(GatewayError.self, from: data)
        if let gateway = gateway, gateway.code != 0 {
            if gateway.code == 16 { throw ZpotifyAPIError.unauthenticated }
            if http.statusCode == 404 { throw ZpotifyAPIError.notFound }
            throw ZpotifyAPIError.httpError(status: http.statusCode, message: gateway.message ?? "Server error")
        }
        if !(200...299).contains(http.statusCode) {
            if gateway == nil && (http.statusCode == 401 || http.statusCode == 403) { throw ZpotifyAPIError.unauthenticated }
            if http.statusCode == 404 { throw ZpotifyAPIError.notFound }
            throw ZpotifyAPIError.httpError(status: http.statusCode, message: gateway?.message ?? HTTPURLResponse.localizedString(forStatusCode: http.statusCode))
        }
        return data
    }
    private func decode<T: Decodable>(_ type: T.Type, _ data: Data) throws -> T {
        let decoder = JSONDecoder(); decoder.dateDecodingStrategy = .custom { decoder in
            let c = try decoder.singleValueContainer(); let s = try c.decode(String.self); let f = ISO8601DateFormatter(); f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]; if let d = f.date(from: s) { return d }; f.formatOptions = [.withInternetDateTime]; guard let d = f.date(from: s) else { throw DecodingError.dataCorruptedError(in: c, debugDescription: "Invalid date") }; return d
        }
        do { return try decoder.decode(type, from: data) } catch { throw ZpotifyAPIError.decodingError(error.localizedDescription) }
    }
    public func getAuthMethods() async throws -> AuthMethodsInfo { try await decode(Methods.self, request("/api/auth/auth_methods", authenticated: false)).model }
    public func testConnection(to server: ServerConfig) async throws -> AuthMethodsInfo { try await decode(Methods.self, request("/api/auth/auth_methods", authenticated: false, server: server, timeout: 10)).model }
    public func loginPassword(login: String, password: String) async throws -> AuthTokens { try await decode(AuthResponse.self, request("/api/auth/sync", body: ["logPass": ["login": login.trimmingCharacters(in: .whitespacesAndNewlines), "password": password]], authenticated: false)).authData }
    public func loginTelegram(idToken: String) async throws -> AuthTokens { try await decode(AuthResponse.self, request("/api/auth/sync", body: ["telegramOauth": ["idToken": idToken]], authenticated: false)).authData }
    public func refreshToken(_ refreshToken: String) async throws -> AuthTokens { try await decode(AuthResponse.self, request("/api/auth/refresh_token", body: ["refreshToken": refreshToken], authenticated: false)).authData }
    public func logout() async throws { _ = try await request("/api/auth/logout", body: [:]) }
    public func me() async throws -> UserProfile { let u = try await decode(MeResponse.self, request("/api/user/me")).userData; return UserProfile(username: u.username, pictureUrl: u.pictureUrl, likedPlaylistId: u.likedPlaylistId) }
    private func paging(_ limit: Int64, _ offset: Int64) -> [String: String] { ["limit": String(limit), "offset": String(offset)] }
    public func listLibraryPlaylists() async throws -> [Playlist] {
        var result: [Playlist] = []
        while result.count < 200 { let data = try await request("/api/playlist/list", body: ["paging": paging(50, Int64(result.count)), "byAuthedUser": true]); let page = try decode(PlaylistsResponse.self, data); let items = page.playlists ?? []; result.append(contentsOf: items.prefix(200 - result.count).map(\.model)); if items.count < 50 || Int64(result.count) >= (page.total?.value ?? Int64.max) { break } }
        return result
    }
    public func getPlaylist(uuid: String) async throws -> Playlist { var allowed = CharacterSet.urlPathAllowed; allowed.remove(charactersIn: "/?#%"); guard let encoded = uuid.addingPercentEncoding(withAllowedCharacters: allowed) else { throw ZpotifyAPIError.invalidAddress }; return try await decode(PlaylistResponse.self, request("/api/playlist/\(encoded)")).playlist.model }
    public func listSongs(playlistId: String, offset: Int64, limit: Int64) async throws -> PlaylistSongPage { let p = try await decode(SongsResponse.self, request("/api/playlist/songs", body: ["playlistId": playlistId, "paging": paging(limit, offset)])); return PlaylistSongPage(songs: (p.songs ?? []).map(\.model), total: p.total?.value ?? 0) }
    public func followPlaylist(uuid: String) async throws { _ = try await request("/api/playlist/follow", body: ["playlistUuid": uuid]) }
    public func unfollowPlaylist(uuid: String) async throws { _ = try await request("/api/playlist/unfollow", body: ["playlistUuid": uuid]) }
    public func likeSong(likedPlaylistId: String, songId: Int64) async throws { _ = try await request("/api/playlist/add_song", body: ["playlistUuid": likedPlaylistId, "songId": songId]) }
    public func unlikeSong(likedPlaylistId: String, songId: Int64) async throws { _ = try await request("/api/playlist/delete_song", body: ["playlistUuid": likedPlaylistId, "songId": songId]) }
    public func search(query: String, limit: Int64) async throws -> SearchResults { try await decode(SearchResponse.self, request("/api/search", body: ["query": query, "paging": paging(limit, 0), "filters": ["tags": []]])).model }
    public func recordSearchQuery(_ query: String) async throws { _ = try await request("/api/search/history/query", body: ["query": query]) }
    public func listSearchHistory() async throws -> [SearchHistoryItem] { let h = try await decode(HistoryResponse.self, request("/api/search/history")); return (h.entries ?? []).map { SearchHistoryItem(query: $0.query ?? "", findingType: $0.findingType, findingId: $0.findingId, findingName: $0.findingName, findingCoverUrl: $0.findingCoverUrl) } }
    public func resolveMediaURL(_ path: String?) -> URL? {
        guard let path = path, !path.isEmpty, !path.hasPrefix("generative:") else { return nil }
        if path.hasPrefix("http://") || path.hasPrefix("https://") { return URL(string: path) }
        let parts = path.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)
        guard var c = URLComponents(string: serverStore.current.origin) else { return nil }
        c.path = "/" + String(parts[0]).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if parts.count > 1 { c.query = String(parts[1]) }
        return c.url
    }
}
