import SwiftUI
import ZpotifyCore

struct LoginFlowView: View {
    @State private var showPassword = false
    var body: some View {
        ZStack { if showPassword { PasswordLoginView(back: { withAnimation { showPassword = false } }).transition(.move(edge: .trailing)) } else { LoginMethodsView(password: { withAnimation { showPassword = true } }).transition(.opacity) } }
    }
}
@MainActor struct LoginMethodsView: View {
    @EnvironmentObject private var container: AppContainer
    @EnvironmentObject private var session: SessionManager
    @State private var methods: AuthMethodsInfo?
    @State private var loading = true
    @State private var error: String?
    @State private var settings = false
    @State private var serverOrigin = ""
    @State private var authenticating = false
    private let coordinator = TelegramOAuthCoordinator()
    let password: () -> Void
    var body: some View {
        ZStack {
            ZpotifyColor.base.ignoresSafeArea()
            Circle().fill(ZpotifyColor.accent.opacity(0.23)).frame(width: 240).blur(radius: 70).offset(x: 170, y: -280)
            Circle().fill(Color.purple.opacity(0.18)).frame(width: 240).blur(radius: 80).offset(x: -160, y: 180)
            VStack {
                HStack { Spacer(); Button { settings = true } label: { Label(container.serverStore.current.displayLabel, systemImage: "gearshape").font(.caption).padding(10).background(ZpotifyColor.surface, in: Capsule()) }.accessibilityIdentifier("serverSettingsButton") }
                Spacer()
                ZpotifyLogo().frame(width: 105, height: 105)
                Text("Zpotify").font(.zpotify(size: 36, weight: .light)).padding(.top, 12)
                Text("Your music. Your rules.").foregroundStyle(ZpotifyColor.secondaryText)
                Spacer()
                if loading { ProgressView().tint(ZpotifyColor.accent) }
                else {
                    if methods?.telegramAvailable == true {
                        Button { Task { await telegram() } } label: { Label("Continue with Telegram", systemImage: "paperplane.fill").frame(maxWidth: .infinity).padding().overlay(Capsule().stroke(ZpotifyColor.secondaryText)) }.disabled(authenticating)
                        Text("or").foregroundStyle(ZpotifyColor.secondaryText).padding(4)
                    }
                    Button(action: password) { Label("Continue with Password", systemImage: "lock.fill").frame(maxWidth: .infinity).padding().background(ZpotifyColor.accent, in: Capsule()) }
                }
                Spacer()
                Text("self-hosted · open source").font(.caption).foregroundStyle(ZpotifyColor.tertiaryText)
            }.padding(24)
            if let error {
                VStack { HStack { Text(error); Spacer(); Button("Retry") { Task { await loadMethods() } }; Button { self.error = nil } label: { Image(systemName: "xmark") } }.font(.caption).padding().background(ZpotifyColor.error, in: RoundedRectangle(cornerRadius: 12)); Spacer() }.padding(.top, 60).padding(.horizontal)
            }
        }
        .sheet(isPresented: $settings, onDismiss: { serverOrigin = container.serverStore.current.origin }) { ServerSettingsView() }
        .task(id: serverOrigin) { await loadMethods() }
    }
    private func loadMethods() async { loading = true; defer { loading = false }; do { methods = try await container.apiClient.getAuthMethods(); error = nil } catch { methods = nil; self.error = error.localizedDescription } }
    private func telegram() async {
        guard let id = methods?.telegramBotId else { return }; authenticating = true; defer { authenticating = false }
        do { let token = try await coordinator.authenticate(clientId: id, origin: container.serverStore.current.origin, callbackScheme: nil); try await session.loginTelegram(idToken: token) } catch { self.error = error.localizedDescription }
    }
}
struct ServerSettingsView: View {
    @EnvironmentObject private var container: AppContainer
    @EnvironmentObject private var session: SessionManager
    @Environment(\.dismiss) private var dismiss
    @State private var address = ""; @State private var tls = true; @State private var toggled = false
    @State private var error: String?; @State private var testing = false
    var body: some View {
        NavigationStack {
            Form {
                Text("Connect to official Zpotify or your own self-hosted server. Enter a domain or address, for example https://zpotify.ru or http://192.168.1.50:8085.").foregroundStyle(ZpotifyColor.secondaryText)
                Text("Current: \(container.serverStore.current.origin)").font(.caption)
                TextField("Server address", text: $address).textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                    .onChange(of: address) { _, value in if value.hasPrefix("http://") { tls = false; toggled = false } else if value.hasPrefix("https://") { tls = true; toggled = false } }
                Toggle("Secure connection (HTTPS / TLS)", isOn: Binding(get: { tls }, set: { tls = $0; toggled = true }))
                if let error { Text(error).foregroundStyle(ZpotifyColor.error) }
                Button { Task { await save() } } label: { HStack { Spacer(); if testing { ProgressView() } else { Text("Connect and save") }; Spacer() }.padding(8) }.disabled(testing)
                Button("Use official default (\(container.serverStore.defaultServer.origin))") { address = container.serverStore.defaultServer.origin; tls = container.serverStore.defaultServer.useTls; toggled = false }
            }.navigationTitle("Server settings").toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }.accessibilityIdentifier("serverSettingsSheet").onAppear { address = container.serverStore.current.origin; tls = container.serverStore.current.useTls }
    }
    @MainActor private func save() async {
        guard let candidate = ServerConfig.parse(address, useTlsOverride: toggled ? tls : nil) else { error = "Enter a valid server address."; return }
        if candidate == container.serverStore.current { dismiss(); return }
        testing = true; defer { testing = false }
        do { _ = try await container.apiClient.testConnection(to: candidate); container.serverStore.save(candidate); if session.isAuthenticated { await session.clearLocalSession() }; dismiss() } catch { self.error = error.localizedDescription }
    }
}
struct PasswordLoginView: View {
    @EnvironmentObject private var session: SessionManager
    @EnvironmentObject private var container: AppContainer
    @State private var username = ""; @State private var password = ""; @State private var visible = false
    @State private var error: String?; @State private var submitting = false
    let back: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Button(action: back) { Image(systemName: "chevron.left").frame(width: 44, height: 44) }
            Text("Sign in").font(.zpotify(size: 30, weight: .bold))
            Text("Server: \(container.serverStore.current.origin)").foregroundStyle(ZpotifyColor.secondaryText)
            TextField("Username", text: $username).textInputAutocapitalization(.never).autocorrectionDisabled().padding().background(ZpotifyColor.surface, in: RoundedRectangle(cornerRadius: 12))
            HStack { if visible { TextField("Password", text: $password) } else { SecureField("Password", text: $password) }; Button { visible.toggle() } label: { Image(systemName: visible ? "eye.slash" : "eye") } }.padding().background(ZpotifyColor.surface, in: RoundedRectangle(cornerRadius: 12))
            if let error { Text(error).foregroundStyle(ZpotifyColor.error) }
            Button { Task { await submit() } } label: { HStack { Spacer(); if submitting { ProgressView() } else { Text("Sign in") }; Spacer() }.padding().background(ZpotifyColor.accent, in: Capsule()) }.disabled(submitting)
            Spacer()
        }.padding(24).background(ZpotifyColor.base.ignoresSafeArea())
    }
    @MainActor private func submit() async {
        let login = username.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !login.isEmpty, !password.isEmpty else { error = "Enter your username and password."; return }
        submitting = true; defer { submitting = false }
        do { try await session.loginPassword(login: login, password: password) } catch ZpotifyAPIError.unauthenticated { error = "Invalid username or password." } catch { self.error = error.localizedDescription }
    }
}
