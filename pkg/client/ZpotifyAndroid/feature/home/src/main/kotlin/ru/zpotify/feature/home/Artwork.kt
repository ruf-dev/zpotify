package ru.zpotify.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.zpotify.core.data.FavoriteSong

@Composable
internal fun CoverWithFallback(
    coverUrl: String?,
    seed: Int,
    name: String,
    modifier: Modifier = Modifier,
    avatarUrl: String? = null,
    avatarLabel: String? = null,
    collectionUuid: String? = null,
    preferAvatar: Boolean = false,
) {
    ru.zpotify.designsystem.CoverWithFallback(
        coverUrl = coverUrl,
        seed = seed,
        name = name,
        modifier = modifier,
        avatarUrl = avatarUrl,
        avatarLabel = avatarLabel,
        collectionUuid = collectionUuid,
        preferAvatar = preferAvatar,
    )
}

@Composable
internal fun GenerativeArtwork(
    seed: Int,
    modifier: Modifier = Modifier,
) {
    ru.zpotify.designsystem.GenerativeArtwork(seed, modifier)
}

@Composable
internal fun GeneratedAvatar(
    username: String,
    modifier: Modifier = Modifier,
) {
    ru.zpotify.designsystem.GeneratedAvatar(username, modifier)
}

internal fun uuidToSeed(uuid: String): Int = ru.zpotify.designsystem.uuidToSeed(uuid)

internal fun generativeIndex(seed: Int): Int = ru.zpotify.designsystem.generativeIndex(seed)

internal fun songCoverSeed(song: FavoriteSong): Int {
    val explicitSeed =
        GenerativeSeedRegex
            .matchEntire(song.coverPath.orEmpty())
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
    if (explicitSeed != null) return explicitSeed
    val uuid = song.id.toString()
    return (uuid.first().code % GENERATIVE_VARIANTS) + 1
}

private val GenerativeSeedRegex = Regex("^generative:(\\d+)$")
private const val GENERATIVE_VARIANTS = 7
