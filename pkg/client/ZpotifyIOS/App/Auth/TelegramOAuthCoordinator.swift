import AuthenticationServices
import UIKit

@MainActor
final class TelegramOAuthCoordinator: NSObject, ASWebAuthenticationPresentationContextProviding {
    enum OAuthError: LocalizedError {
        case unavailable

        var errorDescription: String? {
            "Telegram login failed or was cancelled. You can also sign in with password."
        }
    }

    private var session: ASWebAuthenticationSession?
    private var continuation: CheckedContinuation<String, Error>?

    func authenticate(clientId: String, origin: String, callbackScheme: String?) async throws -> String {
        guard continuation == nil else { throw OAuthError.unavailable }
        var components = URLComponents(string: "https://oauth.telegram.org/auth")
        components?.queryItems = [
            URLQueryItem(name: "bot_id", value: clientId),
            URLQueryItem(name: "origin", value: origin),
            URLQueryItem(name: "request_access", value: "write")
        ]
        guard let url = components?.url else { throw OAuthError.unavailable }
        return try await withCheckedThrowingContinuation { continuation in
            self.continuation = continuation
            let session = ASWebAuthenticationSession(url: url, callbackURLScheme: callbackScheme) { [weak self] callback, _ in
                Task { @MainActor in
                    guard let self else { return }
                    guard let callback, let token = Self.idToken(from: callback) else {
                        self.finish(.failure(OAuthError.unavailable))
                        return
                    }
                    self.finish(.success(token))
                }
            }
            session.presentationContextProvider = self
            session.prefersEphemeralWebBrowserSession = false
            self.session = session
            if !session.start() {
                finish(.failure(OAuthError.unavailable))
            }
        }
    }

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.flatMap(\.windows).first(where: \.isKeyWindow) ?? ASPresentationAnchor()
    }

    private func finish(_ result: Result<String, Error>) {
        let pending = continuation
        continuation = nil
        session = nil
        pending?.resume(with: result)
    }

    private static func idToken(from url: URL) -> String? {
        guard let components = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        let query = components.queryItems ?? []
        var fragment = URLComponents()
        fragment.percentEncodedQuery = components.percentEncodedFragment
        return (query + (fragment.queryItems ?? []))
            .first(where: { $0.name == "id_token" && !($0.value ?? "").isEmpty })?.value
    }
}
