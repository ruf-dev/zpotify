package ru.zpotify.feature.search

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.grpc.ManagedChannel
import ru.zpotify.core.data.SearchRepository
import ru.zpotify.core.network.AuthenticatedCall
import ru.zpotify.core.network.GrpcSearchRepository
import ru.zpotify.core.network.NetworkConfig
import ru.zpotify.core.network.ServerChannelProvider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SearchModule {
    @Provides
    @Singleton
    fun searchRepository(
        channel: ManagedChannel,
        call: AuthenticatedCall,
        config: NetworkConfig,
        channelProvider: ServerChannelProvider,
    ): SearchRepository = GrpcSearchRepository(channel, call, config, { channelProvider.currentConfig() })
}
