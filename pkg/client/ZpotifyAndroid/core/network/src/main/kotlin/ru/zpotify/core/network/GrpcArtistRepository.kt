package ru.zpotify.core.network

import io.grpc.ManagedChannel
import ru.zpotify.api.grpc.ArtistsAPIGrpcKt.ArtistsAPICoroutineStub
import ru.zpotify.api.grpc.GetArtistPage
import ru.zpotify.api.grpc.LikeArtist
import ru.zpotify.api.grpc.ListArtist
import ru.zpotify.api.grpc.Paging
import ru.zpotify.api.grpc.UnlikeArtist
import ru.zpotify.api.grpc.UpdateArtist
import ru.zpotify.core.data.ArtistDetails
import ru.zpotify.core.data.ArtistMediaUpdate
import ru.zpotify.core.data.ArtistPageData
import ru.zpotify.core.data.ArtistRepository
import ru.zpotify.core.data.FavoriteArtist

class GrpcArtistRepository(
    channel: ManagedChannel,
    private val call: AuthenticatedCall,
    config: NetworkConfig,
    private val currentConfig: () -> NetworkConfig = { config },
) : ArtistRepository {
    private val client = ArtistsAPICoroutineStub(channel)

    override suspend fun page(uuid: String): ArtistPageData {
        val request =
            GetArtistPage.Request
                .newBuilder()
                .setArtistUuid(uuid)
                .build()
        val response = call.execute(client, request) { stub, req, headers -> stub.getArtistPage(req, headers) }
        if (!response.hasArtist()) throw IllegalStateException("Artist not found")
        val artistProto = response.artist
        return ArtistPageData(
            artist =
                ArtistDetails(
                    uuid = artistProto.uuid,
                    name = artistProto.name,
                    liked = artistProto.liked,
                    avatarPath =
                        if (artistProto.hasAvatarFilePath()) {
                            artistProto.avatarFilePath.takeIf(String::isNotBlank)
                        } else {
                            null
                        },
                    backgroundCoverPath =
                        if (artistProto.hasBackgroundCoverFilePath()) {
                            artistProto.backgroundCoverFilePath.takeIf(String::isNotBlank)
                        } else {
                            null
                        },
                    canEdit = artistProto.hasCanEdit() && artistProto.canEdit,
                ),
            albums = response.albumsList.map { it.toFavoritePlaylist() },
            singles = response.singlesList.map { it.toFavoritePlaylist() },
            features = response.featuresList.map { it.toFavoriteSong() },
        )
    }

    override suspend fun setLiked(
        uuid: String,
        liked: Boolean,
    ) {
        if (liked) {
            val request =
                LikeArtist.Request
                    .newBuilder()
                    .setArtistUuid(uuid)
                    .build()
            call.execute(client, request) { stub, req, headers -> stub.likeArtist(req, headers) }
        } else {
            val request =
                UnlikeArtist.Request
                    .newBuilder()
                    .setArtistUuid(uuid)
                    .build()
            call.execute(client, request) { stub, req, headers -> stub.unlikeArtist(req, headers) }
        }
    }

    override suspend fun updateArtist(
        uuid: String,
        name: String,
        avatarFileId: Long?,
        backgroundFileId: Long?,
    ): ArtistMediaUpdate {
        val builder =
            UpdateArtist.Request
                .newBuilder()
                .setUuid(uuid)
                .setName(name)
        if (avatarFileId != null) builder.setAvatarFileId(avatarFileId)
        if (backgroundFileId != null) builder.setBackgroundCoverFileId(backgroundFileId)
        val response = call.execute(client, builder.build()) { stub, req, headers -> stub.updateArtist(req, headers) }
        return ArtistMediaUpdate(
            avatarPath =
                if (response.hasAvatarFilePath()) {
                    response.avatarFilePath.takeIf(String::isNotBlank)
                } else {
                    null
                },
            backgroundCoverPath =
                if (response.hasBackgroundCoverFilePath()) {
                    response.backgroundCoverFilePath.takeIf(String::isNotBlank)
                } else {
                    null
                },
        )
    }

    override suspend fun listLikedArtists(limit: Int): List<FavoriteArtist> {
        val request =
            ListArtist.Request
                .newBuilder()
                .setPaging(
                    Paging
                        .newBuilder()
                        .setLimit(limit.toLong())
                        .setOffset(0L)
                        .build(),
                ).setFilters(
                    ListArtist.Filters
                        .newBuilder()
                        .setOnlyLiked(true)
                        .build(),
                ).build()
        val response = call.execute(client, request) { stub, req, headers -> stub.listArtist(req, headers) }
        return response.artistsList
            .map { FavoriteArtist(it.uuid, it.name) }
            .filter { it.uuid.isNotBlank() && it.name.isNotBlank() }
    }

    override fun artworkUrl(path: String?): String? = resolveMediaUrl(currentConfig(), path)
}
