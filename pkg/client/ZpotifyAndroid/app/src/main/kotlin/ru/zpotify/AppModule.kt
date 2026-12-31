package ru.zpotify

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import ru.zpotify.core.data.CacheSettingsStore
import ru.zpotify.core.data.CachedPlaylistRepository
import ru.zpotify.core.data.DownloadRepository
import ru.zpotify.core.data.EncryptedSessionStore
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FileDownloadRepository
import ru.zpotify.core.data.PlaylistCacheController
import ru.zpotify.core.data.PlaylistEditingRepository
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.ServerConfig
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.data.SessionRefresher
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionStore
import ru.zpotify.core.data.SharedPreferencesCacheSettingsStore
import ru.zpotify.core.data.SharedPreferencesServerConfigStore
import ru.zpotify.core.network.AuthApi
import ru.zpotify.core.network.AuthenticatedCall
import ru.zpotify.core.network.GrpcAuthApi
import ru.zpotify.core.network.GrpcFavoritesRepository
import ru.zpotify.core.network.GrpcLogoutApi
import ru.zpotify.core.network.GrpcPlaylistEditingRepository
import ru.zpotify.core.network.GrpcPlaylistRepository
import ru.zpotify.core.network.LogoutApi
import ru.zpotify.core.network.NetworkConfig
import ru.zpotify.core.network.ServerChannelProvider
import ru.zpotify.core.network.ServerConnectionTester
import ru.zpotify.core.network.resolveMediaUrl
import ru.zpotify.feature.auth.OfficialTelegramLoginAdapter
import ru.zpotify.feature.auth.SharedPreferencesTelegramClientIdStore
import ru.zpotify.feature.auth.TelegramClientIdStore
import ru.zpotify.feature.auth.TelegramLoginController
import java.io.File
import javax.inject.Named
import javax.inject.Singleton

@Suppress("TooManyFunctions")
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun sessionStore(
        @ApplicationContext context: Context,
    ): SessionStore = EncryptedSessionStore(context)

    @Provides
    @Singleton
    fun serverConfigStore(
        @ApplicationContext context: Context,
    ): ServerConfigStore =
        SharedPreferencesServerConfigStore(
            prefs = context.getSharedPreferences("zpotify_server_config", Context.MODE_PRIVATE),
            defaultConfig =
                ServerConfig(
                    host = BuildConfig.BACKEND_HOST,
                    port = BuildConfig.BACKEND_PORT,
                    useTls = BuildConfig.BACKEND_USE_TLS,
                ),
        )

    @Provides
    @Singleton
    fun serverChannelProvider(store: ServerConfigStore): ServerChannelProvider = ServerChannelProvider(store)

    @Provides
    fun serverConnectionTester(): ServerConnectionTester = ServerConnectionTester()

    @Provides
    fun networkConfig(channelProvider: ServerChannelProvider): NetworkConfig = channelProvider.currentConfig()

    @Provides
    @Singleton
    fun channel(channelProvider: ServerChannelProvider): ManagedChannel = channelProvider.routingChannel()

    @Provides
    @Singleton
    fun authenticatedCall(sessions: SessionRepository): AuthenticatedCall = AuthenticatedCall(sessions)

    @Provides
    @Singleton
    fun favoritesRepository(
        channel: ManagedChannel,
        call: AuthenticatedCall,
        config: NetworkConfig,
        channelProvider: ServerChannelProvider,
    ): FavoritesRepository =
        GrpcFavoritesRepository(channel, call, config, currentConfig = { channelProvider.currentConfig() })

    @Provides
    @Singleton
    fun playlistSessionState(): PlaylistSessionState = PlaylistSessionState()

    @Provides
    @Singleton
    fun downloadRepository(
        @ApplicationContext context: Context,
        channelProvider: ServerChannelProvider,
    ): DownloadRepository =
        FileDownloadRepository(
            downloadsDir = File(context.filesDir, "downloads"),
            mediaUrlResolver = { path -> resolveMediaUrl(channelProvider.currentConfig(), path) },
        )

    @Provides
    @Singleton
    fun cacheSettingsStore(
        @ApplicationContext context: Context,
    ): CacheSettingsStore =
        SharedPreferencesCacheSettingsStore(
            context.getSharedPreferences("zpotify_cache_settings", Context.MODE_PRIVATE),
        )

    @Provides
    @Singleton
    @Suppress("LongParameterList")
    fun cachedPlaylistRepository(
        channel: ManagedChannel,
        call: AuthenticatedCall,
        config: NetworkConfig,
        channelProvider: ServerChannelProvider,
        cacheSettings: CacheSettingsStore,
        @ApplicationContext context: Context,
    ): CachedPlaylistRepository {
        val grpcRepository =
            GrpcPlaylistRepository(channel, call, config, currentConfig = { channelProvider.currentConfig() })
        return CachedPlaylistRepository(
            delegate = grpcRepository,
            cacheDir = File(context.cacheDir, "playlist_cache"),
            settings = cacheSettings,
        )
    }

    @Provides
    fun playlistRepository(impl: CachedPlaylistRepository): PlaylistRepository = impl

    @Provides
    fun playlistEditingRepository(
        channel: ManagedChannel,
        call: AuthenticatedCall,
    ): PlaylistEditingRepository = GrpcPlaylistEditingRepository(channel, call)

    @Provides
    fun playlistCacheController(impl: CachedPlaylistRepository): PlaylistCacheController = impl

    @Provides
    @Singleton
    fun devUpdateClient(impl: HttpDevUpdateClient): DevUpdateClient = impl

    @Provides
    fun devUpdateInstaller(impl: AndroidDevUpdateInstaller): DevUpdateInstaller = impl

    @Provides
    @Singleton
    fun grpcAuthApi(channel: ManagedChannel): GrpcAuthApi = GrpcAuthApi(channel)

    @Provides
    @Singleton
    fun grpcLogoutApi(
        channel: ManagedChannel,
        authenticatedCall: AuthenticatedCall,
    ): GrpcLogoutApi = GrpcLogoutApi(channel, authenticatedCall)

    @Provides
    fun logoutApi(api: GrpcLogoutApi): LogoutApi = api

    @Provides
    fun authApi(api: GrpcAuthApi): AuthApi = api

    @Provides
    fun sessionRefresher(api: GrpcAuthApi): SessionRefresher = api

    @Provides
    @Singleton
    fun sessionRepository(
        store: SessionStore,
        refresher: SessionRefresher,
    ): SessionRepository = SessionRepository(store, refresher)

    @Provides
    @Named("telegramRedirectUri")
    fun telegramRedirectUri(): String = BuildConfig.TELEGRAM_REDIRECT_URI

    @Provides
    @Singleton
    fun telegramClientIdStore(
        @ApplicationContext context: Context,
    ): TelegramClientIdStore = SharedPreferencesTelegramClientIdStore(context)

    @Provides
    @Singleton
    fun telegramLoginController(
        @Named("telegramRedirectUri") redirectUri: String,
        clientIdStore: TelegramClientIdStore,
    ): TelegramLoginController = OfficialTelegramLoginAdapter(redirectUri, clientIdStore)
}
