import Foundation

public struct ServerConfig: Equatable, Codable, Sendable {
    public let host: String
    public let port: Int
    public let useTls: Bool
    public init(host: String, port: Int, useTls: Bool) { self.host = host; self.port = port; self.useTls = useTls }
    public var authority: String {
        let bare = host.trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
        let h = bare.contains(":") ? "[\(bare)]" : bare
        return (useTls && port == 443) || (!useTls && port == 80) ? h : "\(h):\(port)"
    }
    public var origin: String { "\(useTls ? "https" : "http")://\(authority)" }
    public var displayLabel: String { authority }
    public static let officialDefault = ServerConfig(host: "zpotify.ru", port: 443, useTls: true)
    public static func parse(_ input: String, useTlsOverride: Bool? = nil) -> ServerConfig? {
        var value = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, value.rangeOfCharacter(from: .whitespacesAndNewlines) == nil else { return nil }
        var tls = true
        if value.hasPrefix("http://") { tls = false; value.removeFirst(7) }
        else if value.hasPrefix("https://") { value.removeFirst(8) }
        else if value.contains("://") { return nil }
        tls = useTlsOverride ?? tls
        guard let c = URLComponents(string: "\(tls ? "https" : "http")://\(value)"), let host = c.host, !host.isEmpty,
              c.user == nil, c.password == nil, c.query == nil, c.fragment == nil, c.path.isEmpty || c.path == "/" else { return nil }
        let port = c.port ?? (tls ? 443 : 80)
        guard (1...65535).contains(port) else { return nil }
        return ServerConfig(host: host.trimmingCharacters(in: CharacterSet(charactersIn: "[]")), port: port, useTls: tls)
    }
}
public protocol ServerConfigStoring: AnyObject { var current: ServerConfig { get }; var defaultServer: ServerConfig { get }; func save(_ config: ServerConfig); func resetToDefault() }
public final class UserDefaultsServerConfigStore: ServerConfigStoring {
    private let defaults: UserDefaults
    public let defaultServer: ServerConfig
    public init(defaults: UserDefaults = .standard, defaultServer: ServerConfig = .officialDefault) { self.defaults = defaults; self.defaultServer = defaultServer }
    public var current: ServerConfig { guard let data = defaults.data(forKey: "zpotify.server"), let value = try? JSONDecoder().decode(ServerConfig.self, from: data) else { return defaultServer }; return value }
    public func save(_ config: ServerConfig) { defaults.set(try? JSONEncoder().encode(config), forKey: "zpotify.server") }
    public func resetToDefault() { defaults.removeObject(forKey: "zpotify.server") }
}
public struct Artist: Codable, Equatable, Identifiable, Sendable {
    public let uuid: String; public let name: String; public var id: String { uuid }
    public init(uuid: String, name: String) { self.uuid = uuid; self.name = name }
}
public struct Song: Codable, Equatable, Identifiable, Sendable {
    public let id: Int64; public let title: String; public let artists: [Artist]; public let durationSec: Int; public let filePath: String; public let fileId: Int64; public let coverFilePath: String?
    public var idKey: String { String(id) }
    public init(id: Int64, title: String, artists: [Artist], durationSec: Int, filePath: String, fileId: Int64, coverFilePath: String?) { self.id = id; self.title = title; self.artists = artists; self.durationSec = durationSec; self.filePath = filePath; self.fileId = fileId; self.coverFilePath = coverFilePath }
}
public struct Playlist: Equatable, Identifiable, Sendable {
    public let uuid: String; public let name: String; public let artists: [Artist]; public let playlistDescription: String?; public let songCount: Int?; public let coverFilePath: String?; public let year: Int?; public let kind: String?; public let isPublic: Bool; public let canEdit: Bool?; public let isSaved: Bool?; public let ownerUsername: String?
    public var id: String { uuid }; public var isSingle: Bool { kind == "PLAYLIST_KIND_SINGLE" }; public var isAlbum: Bool { !artists.isEmpty }
    public init(uuid: String, name: String, artists: [Artist], playlistDescription: String?, songCount: Int?, coverFilePath: String?, year: Int?, kind: String?, isPublic: Bool, canEdit: Bool?, isSaved: Bool?, ownerUsername: String?) { self.uuid = uuid; self.name = name; self.artists = artists; self.playlistDescription = playlistDescription; self.songCount = songCount; self.coverFilePath = coverFilePath; self.year = year; self.kind = kind; self.isPublic = isPublic; self.canEdit = canEdit; self.isSaved = isSaved; self.ownerUsername = ownerUsername }
}
public struct UserProfile: Equatable, Sendable { public let username: String; public let pictureUrl: String?; public let likedPlaylistId: String; public init(username: String, pictureUrl: String?, likedPlaylistId: String) { self.username = username; self.pictureUrl = pictureUrl; self.likedPlaylistId = likedPlaylistId } }
public struct AuthMethodsInfo: Equatable, Sendable {
    public let telegramBotId: String?; public let authMethodRawNames: [String]
    public var telegramAvailable: Bool { !(telegramBotId?.isEmpty ?? true) }; public var passwordAvailable: Bool { authMethodRawNames.isEmpty || authMethodRawNames.contains("AuthMethod_Offline") }
    public init(telegramBotId: String?, authMethodRawNames: [String]) { self.telegramBotId = telegramBotId; self.authMethodRawNames = authMethodRawNames }
}
public struct AuthTokens: Codable, Equatable, Sendable { public let accessToken: String; public let refreshToken: String; public let accessExpiresAt: Date?; public let refreshExpiresAt: Date?; public init(accessToken: String, refreshToken: String, accessExpiresAt: Date?, refreshExpiresAt: Date?) { self.accessToken = accessToken; self.refreshToken = refreshToken; self.accessExpiresAt = accessExpiresAt; self.refreshExpiresAt = refreshExpiresAt } }
public struct PlaylistSongPage: Equatable, Sendable { public let songs: [Song]; public let total: Int64; public init(songs: [Song], total: Int64) { self.songs = songs; self.total = total } }
public struct SearchTrackResult: Equatable, Identifiable, Sendable { public let song: Song; public let containerUuid: String?; public let containerName: String?; public let isAlbumContainer: Bool; public var id: Int64 { song.id }; public init(song: Song, containerUuid: String?, containerName: String?, isAlbumContainer: Bool) { self.song = song; self.containerUuid = containerUuid; self.containerName = containerName; self.isAlbumContainer = isAlbumContainer } }
public struct SearchArtistResult: Equatable, Identifiable, Sendable { public let uuid: String; public let name: String; public let avatarFilePath: String?; public var id: String { uuid }; public init(uuid: String, name: String, avatarFilePath: String?) { self.uuid = uuid; self.name = name; self.avatarFilePath = avatarFilePath } }
public struct SearchResults: Equatable, Sendable { public let tracks: [SearchTrackResult]; public let artists: [SearchArtistResult]; public let albums: [Playlist]; public let playlists: [Playlist]; public var isEmpty: Bool { tracks.isEmpty && artists.isEmpty && albums.isEmpty && playlists.isEmpty }; public init(tracks: [SearchTrackResult], artists: [SearchArtistResult], albums: [Playlist], playlists: [Playlist]) { self.tracks = tracks; self.artists = artists; self.albums = albums; self.playlists = playlists } }
public struct SearchHistoryItem: Equatable, Sendable { public let query: String; public let findingType: String?; public let findingId: String?; public let findingName: String?; public let findingCoverUrl: String?; public init(query: String, findingType: String?, findingId: String?, findingName: String?, findingCoverUrl: String?) { self.query = query; self.findingType = findingType; self.findingId = findingId; self.findingName = findingName; self.findingCoverUrl = findingCoverUrl } }
public enum ZpotifyAPIError: Error, Equatable, LocalizedError {
    case invalidAddress, unauthenticated, notFound
    case httpError(status: Int, message: String), decodingError(String), networkError(String)
    public var errorDescription: String? { switch self { case .invalidAddress: return "Invalid server address."; case .unauthenticated: return "Please sign in again."; case .notFound: return "Not found."; case let .httpError(_, message), let .decodingError(message), let .networkError(message): return message } }
}
public protocol TokenStoring: AnyObject { func loadTokens() -> AuthTokens?; func saveTokens(_ tokens: AuthTokens?) }
public typealias TokenStore = TokenStoring
public final class UserDefaultsTokenStore: TokenStoring {
    private let defaults: UserDefaults; private let key: String
    public init(defaults: UserDefaults = .standard, keyPrefix: String = "zpotify.tokens") { self.defaults = defaults; key = keyPrefix }
    public func loadTokens() -> AuthTokens? { guard let data = defaults.data(forKey: key) else { return nil }; return try? JSONDecoder().decode(AuthTokens.self, from: data) }
    public func saveTokens(_ tokens: AuthTokens?) { if let tokens = tokens, let data = try? JSONEncoder().encode(tokens) { defaults.set(data, forKey: key) } else { defaults.removeObject(forKey: key) } }
}
