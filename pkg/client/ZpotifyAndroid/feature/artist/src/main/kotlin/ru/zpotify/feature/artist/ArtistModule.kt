package ru.zpotify.feature.artist

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.grpc.ManagedChannel
import ru.zpotify.core.data.ArtistRepository
import ru.zpotify.core.network.AuthenticatedCall
import ru.zpotify.core.network.GrpcArtistRepository
import ru.zpotify.core.network.ServerChannelProvider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ArtistModule {
    @Provides
    @Singleton
    fun artistRepository(
        channel: ManagedChannel,
        call: AuthenticatedCall,
        channelProvider: ServerChannelProvider,
    ): ArtistRepository =
        GrpcArtistRepository(
            channel = channel,
            call = call,
            config = channelProvider.currentConfig(),
            currentConfig = { channelProvider.currentConfig() },
        )
}
