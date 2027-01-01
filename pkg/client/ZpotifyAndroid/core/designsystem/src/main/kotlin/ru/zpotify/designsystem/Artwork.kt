@file:Suppress("MagicNumber")

package ru.zpotify.designsystem

import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.toBitmap
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing
import kotlin.math.abs

private val sharedCoverBitmaps =
    object : LruCache<String, ImageBitmap>(SHARED_COVER_CACHE_MAX_BYTES) {
        override fun sizeOf(
            key: String,
            value: ImageBitmap,
        ): Int = (value.width * value.height * 4).coerceAtLeast(1)
    }

private const val SHARED_COVER_CACHE_MAX_BYTES = 48 * 1024 * 1024

private fun registerCollectionCover(
    collectionUuid: String?,
    effectiveUrl: String?,
) {
    if (!collectionUuid.isNullOrBlank() && !effectiveUrl.isNullOrBlank()) {
        CoverFlightRegistry.cardArtUrls[collectionUuid] = effectiveUrl
    }
}

@Composable
private fun CoverUnderlay(
    effectiveUrl: String?,
    cachedBitmap: ImageBitmap?,
    loadFailed: Boolean,
    seed: Int,
    centerSquare: Boolean,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val artworkSize = minOf(maxWidth, maxHeight)
        val generativeModifier =
            if (centerSquare) {
                Modifier.align(Alignment.Center).size(artworkSize)
            } else {
                Modifier.fillMaxSize()
            }
        if (effectiveUrl.isNullOrBlank() || (loadFailed && cachedBitmap == null)) {
            GenerativeArtwork(seed = seed, modifier = generativeModifier)
        } else if (cachedBitmap != null && !loadFailed) {
            Image(
                bitmap = cachedBitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun CoverWithFallback(
    coverUrl: String?,
    seed: Int,
    name: String,
    modifier: Modifier = Modifier,
    avatarUrl: String? = null,
    avatarLabel: String? = null,
    centerSquare: Boolean = false,
    collectionUuid: String? = null,
    preferAvatar: Boolean = false,
) {
    val useAvatarCover = preferAvatar && !avatarUrl.isNullOrBlank()
    val effectiveUrl = if (useAvatarCover) avatarUrl else coverUrl
    var loadFailed by remember(effectiveUrl) { mutableStateOf(false) }
    var loadedBitmap by remember(effectiveUrl) { mutableStateOf<ImageBitmap?>(null) }
    val cachedBitmap = loadedBitmap ?: effectiveUrl?.let { sharedCoverBitmaps.get(it) }
    SideEffect { registerCollectionCover(collectionUuid, effectiveUrl) }
    BoxWithConstraints(modifier) {
        CoverUnderlay(effectiveUrl, cachedBitmap, loadFailed, seed, centerSquare)
        when {
            !effectiveUrl.isNullOrBlank() && !loadFailed -> {
                AsyncImage(
                    model = effectiveUrl,
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        val bitmap =
                            state.result.image
                                .toBitmap()
                                .asImageBitmap()
                        sharedCoverBitmaps.put(effectiveUrl, bitmap)
                        loadedBitmap = bitmap
                    },
                    onError = { loadFailed = true },
                )
                if (useAvatarCover) {
                    AvatarLabelOverlay(avatarLabel)
                }
            }

            !avatarUrl.isNullOrBlank() && loadFailed -> {
                AvatarCover(
                    url = avatarUrl,
                    name = name,
                    label = avatarLabel,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.AvatarLabelOverlay(label: String?) {
    if (label.isNullOrBlank()) return
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, ArtworkAvatarLabelScrim),
                    ),
                ).padding(horizontal = BrandSpacing.SpaceMd, vertical = BrandSpacing.SpaceSm),
    ) {
        Text(
            text = label.uppercase(),
            color = BrandColors.ColorFgWhite,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = ArtworkAvatarLabelLetterSpacing,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BoxScope.AvatarCover(
    url: String,
    name: String,
    label: String?,
) {
    var failed by remember(url) { mutableStateOf(false) }
    if (!failed) {
        AsyncImage(
            model = url,
            contentDescription = name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onError = { failed = true },
        )
        if (!label.isNullOrBlank()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, ArtworkAvatarLabelScrim),
                            ),
                        ).padding(horizontal = BrandSpacing.SpaceMd, vertical = BrandSpacing.SpaceSm),
            ) {
                Text(
                    text = label.uppercase(),
                    color = BrandColors.ColorFgWhite,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = ArtworkAvatarLabelLetterSpacing,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Suppress("CyclomaticComplexMethod")
@Composable
fun GenerativeArtwork(
    seed: Int,
    modifier: Modifier = Modifier,
) {
    val index = generativeIndex(seed)
    val palette = GenerativePalettes[index]
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val unit = size.minDimension

        fun circle(
            color: Color,
            x: Float,
            y: Float,
            radius: Float,
            alpha: Float = 1f,
        ) {
            drawCircle(
                color = color,
                radius = unit * radius,
                center = Offset(width * x, height * y),
                alpha = alpha,
            )
        }

        fun rectangle(
            color: Color,
            x: Float,
            y: Float,
            rectWidth: Float,
            rectHeight: Float,
            radius: Float = 0f,
            alpha: Float = 1f,
        ) {
            drawRoundRect(
                color = color,
                topLeft = Offset(width * x, height * y),
                size = Size(width * rectWidth, height * rectHeight),
                cornerRadius = CornerRadius(unit * radius),
                alpha = alpha,
            )
        }

        drawRect(palette[0])
        when (index) {
            0 -> {
                circle(palette[2], 0.3f, 0.3f, 0.35f, 0.7f)
                circle(palette[3], 0.7f, 0.7f, 0.3f, 0.8f)
                circle(palette[1], 0.6f, 0.25f, 0.2f, 0.5f)
            }

            1 -> {
                rectangle(palette[1], 0f, 0.55f, 1f, 0.5f)
                rectangle(palette[2], 0.3f, 0.25f, 0.5f, 0.5f, 0.08f, 0.8f)
                circle(palette[3], 0.7f, 0.35f, 0.18f)
            }

            2 -> {
                val path =
                    Path().apply {
                        moveTo(0f, height)
                        quadraticTo(width * 0.5f, 0f, width, height)
                        close()
                    }
                drawPath(path, palette[1], alpha = 0.7f)
                circle(palette[3], 0.5f, 0.5f, 0.22f)
                circle(palette[2], 0.2f, 0.2f, 0.12f, 0.9f)
            }

            3 -> {
                rectangle(palette[1], 0.05f, 0.05f, 0.42f, 0.42f, 0.06f)
                rectangle(palette[2], 0.53f, 0.05f, 0.42f, 0.42f, 0.06f)
                rectangle(palette[3], 0.05f, 0.53f, 0.42f, 0.42f, 0.06f, 0.9f)
                rectangle(palette[2], 0.53f, 0.53f, 0.42f, 0.42f, 0.06f, 0.6f)
            }

            4 -> {
                fun wave(
                    y: Float,
                    peak: Float,
                ): Path =
                    Path().apply {
                        moveTo(0f, height * y)
                        quadraticTo(width * 0.25f, height * peak, width * 0.5f, height * y)
                        quadraticTo(width * 0.75f, height * (2f * y - peak), width, height * y)
                        lineTo(width, height)
                        lineTo(0f, height)
                        close()
                    }
                drawPath(wave(0.6f, 0.3f), palette[1], alpha = 0.8f)
                drawPath(wave(0.4f, 0.1f), palette[2], alpha = 0.6f)
                circle(palette[3], 0.5f, 0.3f, 0.15f)
            }

            5 -> {
                val first =
                    Path().apply {
                        moveTo(0f, height)
                        lineTo(width * 0.5f, 0f)
                        lineTo(width, height)
                        close()
                    }
                val second =
                    Path().apply {
                        moveTo(width * 0.25f, height)
                        lineTo(width * 0.75f, height * 0.2f)
                        lineTo(width, height)
                        close()
                    }
                drawPath(first, palette[1], alpha = 0.7f)
                drawPath(second, palette[2], alpha = 0.7f)
                circle(palette[3], 0.5f, 0.55f, 0.15f)
            }

            else -> {
                circle(palette[1], 0.5f, 0.5f, 0.46f)
                circle(palette[2], 0.5f, 0.5f, 0.32f)
                circle(palette[3], 0.5f, 0.5f, 0.18f)
                circle(palette[0], 0.5f, 0.5f, 0.07f)
            }
        }
    }
}

@Composable
fun GeneratedAvatar(
    username: String,
    modifier: Modifier = Modifier,
) {
    if (username.isEmpty()) return
    val hash = avatarHash(username)
    val background =
        Color.hsl(
            hue = Math.floorMod(hash, 360).toFloat(),
            saturation = 0.2f,
            lightness = 0.95f,
        )
    val foreground =
        Color.hsl(
            hue = abs(hash % 360).toFloat(),
            saturation = 0.7f,
            lightness = 0.6f,
        )
    Canvas(modifier) {
        drawRect(background)
        val cellWidth = size.width / AVATAR_GRID_SIZE
        val cellHeight = size.height / AVATAR_GRID_SIZE
        repeat(AVATAR_CELL_COUNT) { index ->
            val filled = abs((hash shr (index % AVATAR_HASH_BITS)).toLong()) and 1L != 0L
            if (filled) {
                drawRect(
                    color = foreground,
                    topLeft =
                        Offset(
                            x = (index % AVATAR_GRID_SIZE) * cellWidth,
                            y = (index / AVATAR_ROW_DIVISOR) * cellHeight,
                        ),
                    size = Size(cellWidth, cellHeight),
                )
            }
        }
    }
}

fun uuidToSeed(uuid: String): Int = (uuid.sumOf { it.code } % GENERATIVE_VARIANTS) + 1

fun generativeIndex(seed: Int): Int = Math.floorMod(seed.toLong() - 1L, GENERATIVE_VARIANTS.toLong()).toInt()

private fun avatarHash(value: String): Int {
    var hash = 0
    for (index in value.length - 1 downTo 1) {
        hash = value[index].code + ((hash shl 8) - hash)
    }
    return hash
}

private val GenerativePalettes =
    listOf(
        listOf(Color(0xff1a0a2e), Color(0xff4a1280), Color(0xff8b21c8), Color(0xffc44dff)),
        listOf(Color(0xff0a1628), Color(0xff1a3a6e), Color(0xff2d6abf), Color(0xff5b9ef5)),
        listOf(Color(0xff1a0a0a), Color(0xff6e1a1a), Color(0xffc44444), Color(0xffff7070)),
        listOf(Color(0xff0a1a0f), Color(0xff1a5c2e), Color(0xff2db36a), Color(0xff5bf5a0)),
        listOf(Color(0xff1a1500), Color(0xff5c4a00), Color(0xffc4a200), Color(0xffffd454)),
        listOf(Color(0xff0f0a1a), Color(0xff2e1a5c), Color(0xff6a3db3), Color(0xffb07bf5)),
        listOf(Color(0xff001a1a), Color(0xff005c5c), Color(0xff00a2a2), Color(0xff4dfafa)),
    )

private const val GENERATIVE_VARIANTS = 7
private const val AVATAR_GRID_SIZE = 5
private const val AVATAR_CELL_COUNT = 25
private const val AVATAR_HASH_BITS = 24
private const val AVATAR_ROW_DIVISOR = 3

private val ArtworkAvatarLabelScrim = Color.Black.copy(alpha = 0.75f)
private val ArtworkAvatarLabelLetterSpacing = 0.55.sp
