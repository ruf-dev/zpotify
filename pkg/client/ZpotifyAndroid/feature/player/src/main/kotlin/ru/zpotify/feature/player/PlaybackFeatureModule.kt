package ru.zpotify.feature.player

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.grpc.ManagedChannel
import ru.zpotify.core.data.CrossPlayController
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.network.GrpcPlaybackRepository
import ru.zpotify.core.network.PlaybackGateway
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackCrossPlayBindingsModule {
    @Binds
    @Singleton
    abstract fun bindCrossPlayController(impl: CrossPlayCoordinator): CrossPlayController
}

@Module
@InstallIn(SingletonComponent::class)
object PlaybackGatewayModule {
    @Provides
    @Singleton
    fun providePlaybackGateway(
        channel: ManagedChannel,
        sessions: SessionRepository,
        @ApplicationContext context: Context,
    ): PlaybackGateway =
        GrpcPlaybackRepository(
            channel = channel,
            sessions = sessions,
            clientVersion = appVersionName(context),
        )

    internal fun appVersionName(context: Context): String {
        val packageManager = context.packageManager
        val info =
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.getPackageInfo(context.packageName, 0)
                }
            }.getOrNull()
        return info?.versionName?.takeIf { it.isNotBlank() } ?: "0"
    }
}
