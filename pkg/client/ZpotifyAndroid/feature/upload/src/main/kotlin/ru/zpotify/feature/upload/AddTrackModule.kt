package ru.zpotify.feature.upload

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.grpc.ManagedChannel
import ru.zpotify.core.data.AddTrackRepository
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.network.AuthenticatedCall
import ru.zpotify.core.network.GrpcAddTrackRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class UploadFileModule {
    @Binds
    @Singleton
    abstract fun bindUploadFileReader(impl: AndroidUploadFileReader): UploadFileReader

    companion object {
        @Provides
        @Singleton
        fun provideAddTrackRepository(
            channel: ManagedChannel,
            call: AuthenticatedCall,
            sessions: SessionRepository,
            serverConfigStore: ServerConfigStore,
        ): AddTrackRepository = GrpcAddTrackRepository(channel, call, sessions, serverConfigStore)
    }
}
