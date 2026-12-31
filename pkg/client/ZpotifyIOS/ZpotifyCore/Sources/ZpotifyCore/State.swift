import Foundation
import Combine
@MainActor public final class SessionManager: ObservableObject {
 @Published public private(set) var isAuthenticated = false
 @Published public private(set) var isRestoring = true
 @Published public private(set) var currentUser: UserProfile?
 @Published public private(set) var sessionNotice: String?
 public let api: ZpotifyAPI; public let tokenStore: TokenStore
 public init(api: ZpotifyAPI, tokenStore: TokenStore) { self.api = api; self.tokenStore = tokenStore; if let client = api as? ZpotifyAPIClient { client.onSessionInvalidated = { [weak self] in DispatchQueue.main.async { self?.isAuthenticated = false; self?.currentUser = nil; self?.sessionNotice = "Your session expired. Please sign in again." } } } }
 public func restore() async { isRestoring = true; defer { isRestoring = false }; guard tokenStore.loadTokens() != nil else { isAuthenticated = false; currentUser = nil; return }; do { currentUser = try await api.me(); isAuthenticated = true } catch ZpotifyAPIError.unauthenticated { tokenStore.saveTokens(nil); currentUser = nil; isAuthenticated = false } catch { isAuthenticated = true } }
 public func loginPassword(login: String, password: String) async throws { let tokens = try await api.loginPassword(login: login, password: password); await finish(tokens) }
 public func loginTelegram(idToken: String) async throws { let tokens = try await api.loginTelegram(idToken: idToken); await finish(tokens) }
 private func finish(_ tokens: AuthTokens) async { tokenStore.saveTokens(tokens); currentUser = try? await api.me(); sessionNotice = nil; isAuthenticated = true }
 public func logout() async { _ = try? await api.logout(); await clearLocalSession() }
 public func clearLocalSession() async { tokenStore.saveTokens(nil); isAuthenticated = false; currentUser = nil }
}
public struct DownloadedItem: Codable, Equatable, Identifiable, Sendable {
 public let song: Song; public let localPath: String; public let coverLocalPath: String?; public let sourcePlaylistName: String?; public let downloadedAt: Date; public var id: Int64 { song.id }
 public init(song: Song, localPath: String, coverLocalPath: String?, sourcePlaylistName: String?, downloadedAt: Date) { self.song = song; self.localPath = localPath; self.coverLocalPath = coverLocalPath; self.sourcePlaylistName = sourcePlaylistName; self.downloadedAt = downloadedAt }
}
@MainActor public final class DownloadManager: ObservableObject {
 @Published public private(set) var items: [DownloadedItem]; @Published public private(set) var activeIds: Set<Int64> = []
 private let api: ZpotifyAPI; private let directory: URL; private let session: URLSession
 private var indexURL: URL { directory.appendingPathComponent("index.json") }
 public init(api: ZpotifyAPI, directory: URL? = nil, urlSession: URLSession = .shared) { self.api = api; self.directory = directory ?? FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("ZpotifyDownloads", isDirectory: true); session = urlSession; try? FileManager.default.createDirectory(at: self.directory, withIntermediateDirectories: true); let index = self.directory.appendingPathComponent("index.json"); let saved = (try? Data(contentsOf: index)).flatMap { try? JSONDecoder().decode([DownloadedItem].self, from: $0) } ?? []; items = saved.filter { FileManager.default.fileExists(atPath: $0.localPath) }.sorted { $0.downloadedAt > $1.downloadedAt }; persist() }
 private func persist() { if let data = try? JSONEncoder().encode(items) { try? data.write(to: indexURL, options: .atomic) } }
 public func localFileURL(for songId: Int64) -> URL? { guard let path = items.first(where: { $0.id == songId })?.localPath, FileManager.default.fileExists(atPath: path) else { return nil }; return URL(fileURLWithPath: path) }
 public func localCoverURL(for songId: Int64) -> URL? { guard let path = items.first(where: { $0.id == songId })?.coverLocalPath, FileManager.default.fileExists(atPath: path) else { return nil }; return URL(fileURLWithPath: path) }
 private func fetch(_ url: URL, target: URL) async throws { let (temp, response) = try await session.download(for: URLRequest(url: url, timeoutInterval: 15)); guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else { throw ZpotifyAPIError.httpError(status: (response as? HTTPURLResponse)?.statusCode ?? 0, message: "Download failed") }; if FileManager.default.fileExists(atPath: target.path) { try FileManager.default.removeItem(at: target) }; try FileManager.default.moveItem(at: temp, to: target) }
 public func download(song: Song, sourcePlaylistName: String?) async throws { guard localFileURL(for: song.id) == nil, !activeIds.contains(song.id) else { return }; guard let url = api.resolveMediaURL(song.filePath) else { throw ZpotifyAPIError.invalidAddress }; activeIds.insert(song.id); defer { activeIds.remove(song.id) }; let ext = url.pathExtension; let valid = !ext.isEmpty && ext.count <= 5 && ext.unicodeScalars.allSatisfy { CharacterSet.alphanumerics.contains($0) }; let target = directory.appendingPathComponent("\(song.id).\(valid ? ext : "audio")"); try await fetch(url, target: target); var coverPath: String?; if let coverURL = api.resolveMediaURL(song.coverFilePath) { let cover = directory.appendingPathComponent("\(song.id).cover"); if (try? await fetch(coverURL, target: cover)) != nil { coverPath = cover.path } }; items.removeAll { $0.id == song.id }; items.insert(DownloadedItem(song: song, localPath: target.path, coverLocalPath: coverPath, sourcePlaylistName: sourcePlaylistName, downloadedAt: Date()), at: 0); persist() }
 public func remove(songId: Int64) { for item in items where item.id == songId { try? FileManager.default.removeItem(atPath: item.localPath); if let cover = item.coverLocalPath { try? FileManager.default.removeItem(atPath: cover) } }; items.removeAll { $0.id == songId }; persist() }
}
public struct PlayerQueue: Equatable, Sendable {
 public var tracks: [Song]; public var index: Int; public let sourceId: String; public var fallbackCoverPath: String?
 public var current: Song? { tracks.indices.contains(index) ? tracks[index] : nil }; public var hasNext: Bool { index >= 0 && index < tracks.count - 1 }; public var hasPrevious: Bool { index > 0 && index < tracks.count }
 public init?(tracks: [Song], startIndex: Int, sourceId: String, fallbackCoverPath: String?) { guard !tracks.isEmpty else { return nil }; self.tracks = tracks; index = min(max(startIndex, 0), tracks.count - 1); self.sourceId = sourceId; self.fallbackCoverPath = fallbackCoverPath }
 public mutating func moveNext() -> Bool { guard hasNext else { return false }; index += 1; return true }
 public mutating func movePrevious() -> Bool { guard hasPrevious else { return false }; index -= 1; return true }
}
public struct PlayerPersistenceState: Codable, Equatable { public var tracks: [Song]; public var index: Int; public var positionMs: Int64; public var sourceId: String; public var fallbackCoverPath: String?; public init(tracks: [Song], index: Int, positionMs: Int64, sourceId: String, fallbackCoverPath: String?) { self.tracks = tracks; self.index = index; self.positionMs = positionMs; self.sourceId = sourceId; self.fallbackCoverPath = fallbackCoverPath } }
public final class PlayerStateStore { private let defaults: UserDefaults; private let key: String; public init(defaults: UserDefaults = .standard, key: String = "zpotify.player.lastQueue") { self.defaults = defaults; self.key = key }; public func load() -> PlayerPersistenceState? { guard let data = defaults.data(forKey: key) else { return nil }; return try? JSONDecoder().decode(PlayerPersistenceState.self, from: data) }; public func save(_ state: PlayerPersistenceState) { if let data = try? JSONEncoder().encode(state) { defaults.set(data, forKey: key) } }; public func clear() { defaults.removeObject(forKey: key) } }
