@file:Suppress("ktlint:standard:max-line-length")

package ru.zpotify.feature.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import ru.zpotify.core.data.DownloadRepository
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackRepeatMode
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.network.NetworkConfig
import ru.zpotify.core.network.resolveMediaUrl
import ru.zpotify.core.network.toNetworkConfig
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackModule {
    @Binds @Singleton
    abstract fun bindPlaybackController(controller: Media3PlaybackController): PlaybackController
}

@Singleton
@Suppress("TooManyFunctions", "MagicNumber")
class Media3PlaybackController
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val downloads: DownloadRepository,
        private val serverConfigStore: ServerConfigStore,
    ) : PlaybackController {
        private val prefs = context.getSharedPreferences("zpotify_playback_state", Context.MODE_PRIVATE)
        private val handler = Handler(Looper.getMainLooper())
        private val mutableState =
            MutableStateFlow(
                PlaybackUiState(
                    shuffleEnabled = prefs.getBoolean("shuffle_enabled", false),
                    repeatMode = repeatMode(prefs.getInt("repeat_mode", Player.REPEAT_MODE_OFF)),
                ),
            )
        override val state: StateFlow<PlaybackUiState> = mutableState
        private var player: MediaController? = null
        private var tracks = emptyList<FavoriteSong>()
        private var sourceId = ""
        private var fallback: String? = null
        private var failed = false
        private val pending = mutableListOf<(MediaController) -> Unit>()
        private var replaceRestoredQueue = false
        private val ticker =
            object : Runnable {
                private var ticks = 0

                override fun run() {
                    player?.let { p ->
                        update(p)
                        if (p.isPlaying && ++ticks >= 10) {
                            save(p)
                            ticks = 0
                        }
                    }
                    handler.postDelayed(this, 500)
                }
            }
        private val listener =
            object : Player.Listener {
                override fun onEvents(
                    player: Player,
                    events: Player.Events,
                ) {
                    val p = this@Media3PlaybackController.player ?: return
                    update(p)
                }

                override fun onMediaItemTransition(
                    mediaItem: MediaItem?,
                    reason: Int,
                ) {
                    player?.let {
                        update(it)
                        save(it)
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isPlaying) player?.let { save(it) }
                }

                override fun onPlayerError(error: PlaybackException) {
                    failed = true
                    player?.let { update(it) }
                }
            }

        init {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener({
                runCatching { future.get() }.getOrNull()?.let { connected ->
                    player = connected
                    if (!replaceRestoredQueue) restore(connected)
                    // Toggling shuffle after queue restoration preserves the selected media item.
                    connected.shuffleModeEnabled = prefs.getBoolean("shuffle_enabled", false)
                    connected.repeatMode = prefs.getInt("repeat_mode", Player.REPEAT_MODE_OFF)
                    connected.addListener(listener)
                    pending.toList().forEach { it(connected) }
                    pending.clear()
                    update(connected)
                }
            }, ContextCompat.getMainExecutor(context))
            handler.post(ticker)
        }

        private fun command(action: (MediaController) -> Unit) {
            val p = player
            if (p == null) pending.add(action) else action(p)
        }

        override fun playQueue(
            sourceId: String,
            tracks: List<FavoriteSong>,
            startIndex: Int,
            fallbackCoverPath: String?,
        ) {
            val valid = tracks.filter { it.filePath.isNotBlank() }
            if (valid.isEmpty()) return
            val selected =
                tracks.drop(startIndex.coerceIn(0, tracks.size)).firstOrNull { it.filePath.isNotBlank() }
                    ?: valid.last()
            if (player == null) replaceRestoredQueue = true
            command { p ->
                this.tracks = valid
                this.sourceId = sourceId
                fallback = fallbackCoverPath
                failed = false
                p.setMediaItems(valid.map { mediaItem(it) }, valid.indexOf(selected), 0)
                p.prepare()
                p.play()
                update(p)
                save(p)
            }
        }

        override fun play() =
            command { p ->
                if (failed || p.playbackState == Player.STATE_ENDED || p.playbackState == Player.STATE_IDLE) {
                    failed = false
                    p.prepare()
                }
                p.play()
                update(p)
            }

        override fun pause() =
            command { p ->
                p.pause()
                update(p)
                save(p)
            }

        override fun togglePlayPause() =
            command { p ->
                if (failed || p.playbackState == Player.STATE_ENDED || p.playbackState == Player.STATE_IDLE) {
                    failed = false
                    p.prepare()
                    p.play()
                } else if (p.isPlaying && p.playbackState != Player.STATE_BUFFERING) {
                    p.pause()
                    save(p)
                } else {
                    p.play()
                }
                update(p)
            }

        override fun toggleShuffle() {
            val enabled = !mutableState.value.shuffleEnabled
            mutableState.value = mutableState.value.copy(shuffleEnabled = enabled)
            prefs.edit().putBoolean("shuffle_enabled", enabled).apply()
            command { p -> p.shuffleModeEnabled = enabled }
        }

        override fun cycleRepeatMode() {
            val mode =
                when (mutableState.value.repeatMode) {
                    PlaybackRepeatMode.OFF -> Player.REPEAT_MODE_ALL
                    PlaybackRepeatMode.ALL -> Player.REPEAT_MODE_ONE
                    PlaybackRepeatMode.ONE -> Player.REPEAT_MODE_OFF
                }
            mutableState.value = mutableState.value.copy(repeatMode = repeatMode(mode))
            prefs.edit().putInt("repeat_mode", mode).apply()
            command { p -> p.repeatMode = mode }
        }

        private fun repeatMode(mode: Int): PlaybackRepeatMode =
            when (mode) {
                Player.REPEAT_MODE_ALL -> PlaybackRepeatMode.ALL
                Player.REPEAT_MODE_ONE -> PlaybackRepeatMode.ONE
                else -> PlaybackRepeatMode.OFF
            }

        override fun next() = move(1)

        override fun previous() = move(-1)

        private fun move(delta: Int) =
            command { p ->
                val index = p.currentMediaItemIndex + delta
                if (index in tracks.indices) {
                    failed = false
                    p.seekTo(index, 0)
                    p.play()
                    update(p)
                    save(p)
                }
            }

        override fun seekToFraction(fraction: Float) =
            seekToPosition((state.value.durationMs * fraction.coerceIn(0f, 1f)).toLong())

        override fun seekToPosition(positionMs: Long) =
            command { p ->
                p.seekTo(positionMs.coerceAtLeast(0L))
                update(p)
                save(p)
            }

        override fun clear() {
            prefs.edit().clear().apply()
            if (player == null) replaceRestoredQueue = true
            command { p ->
                tracks = emptyList()
                sourceId = ""
                fallback = null
                failed = false
                p.stop()
                p.clearMediaItems()
                p.shuffleModeEnabled = false
                p.repeatMode = Player.REPEAT_MODE_OFF
                mutableState.value = PlaybackUiState()
                prefs.edit().clear().apply()
            }
        }

        private fun mediaItem(song: FavoriteSong): MediaItem {
            val audio =
                downloads.localFileFor(song.id)?.let { Uri.fromFile(File(it)) }
                    ?: Uri.parse(resolveMediaUrl(serverConfigStore.config.value.toNetworkConfig(), song.filePath))
            val metadata =
                MediaMetadata
                    .Builder()
                    .setTitle(song.title)
                    .setArtist(song.artists.joinToString(", ") { it.name })
                    .setArtworkUri(cover(song)?.let(Uri::parse))
                    .build()
            return MediaItem
                .Builder()
                .setMediaId(song.id.toString())
                .setUri(audio)
                .setMediaMetadata(metadata)
                .build()
        }

        private fun cover(song: FavoriteSong): String? =
            downloads.localCoverFor(song.id)?.let { Uri.fromFile(File(it)).toString() }
                ?: resolveMediaUrl(serverConfigStore.config.value.toNetworkConfig(), song.coverPath ?: fallback)

        private fun update(p: MediaController) {
            val index = p.currentMediaItemIndex.coerceAtLeast(0)
            val song = tracks.getOrNull(index)
            val duration =
                p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: ((song?.durationSec ?: 0).toLong() * 1000)
            mutableState.value =
                PlaybackUiState(
                    currentSong = song,
                    coverUrl = song?.let(::cover),
                    isPlaying = p.isPlaying && !failed,
                    isBuffering = p.playbackState == Player.STATE_BUFFERING,
                    positionMs = p.currentPosition.coerceAtLeast(0),
                    durationMs = duration,
                    bufferedFraction =
                        if (duration >
                            0
                        ) {
                            (p.bufferedPosition.toFloat() / duration).coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                    queueSize = tracks.size,
                    queueIndex = index,
                    hasNext = index < tracks.lastIndex,
                    hasPrevious = index > 0 && tracks.isNotEmpty(),
                    error = failed,
                    shuffleEnabled = p.shuffleModeEnabled,
                    repeatMode = repeatMode(p.repeatMode),
                    sourceId = sourceId.takeIf { it.isNotBlank() },
                    queue = tracks.toList(),
                    playbackEnded = p.playbackState == Player.STATE_ENDED && !failed,
                )
        }

        private fun save(p: MediaController) {
            if (tracks.isEmpty()) return
            val array = JSONArray()
            tracks.forEach { song ->
                val artists = JSONArray()
                song.artists.forEach { artists.put(JSONObject().put("uuid", it.uuid).put("name", it.name)) }
                array.put(
                    JSONObject()
                        .put("id", song.id)
                        .put("title", song.title)
                        .put("artists", artists)
                        .put("durationSec", song.durationSec)
                        .put("filePath", song.filePath)
                        .put("fileId", song.fileId)
                        .put("coverPath", song.coverPath ?: JSONObject.NULL),
                )
            }
            val json =
                JSONObject()
                    .put("sourceId", sourceId)
                    .put("fallbackCoverPath", fallback ?: JSONObject.NULL)
                    .put("positionMs", p.currentPosition)
                    .put("queueIndex", p.currentMediaItemIndex)
                    .put("tracks", array)
            prefs.edit().putString("state", json.toString()).apply()
        }

        private fun restore(p: MediaController) {
            runCatching {
                val json = JSONObject(prefs.getString("state", null) ?: return)
                val array = json.getJSONArray("tracks")
                val restored =
                    (0 until array.length()).map { i ->
                        val item = array.getJSONObject(i)
                        val artists = item.getJSONArray("artists")
                        FavoriteSong(
                            item.getLong("id"),
                            item.getString("title"),
                            (0 until artists.length()).map { j ->
                                val artist = artists.getJSONObject(j)
                                FavoriteArtist(artist.getString("uuid"), artist.getString("name"))
                            },
                            item.getInt("durationSec"),
                            item.getString("filePath"),
                            item.getLong("fileId"),
                            item.optString("coverPath").takeUnless {
                                it.isBlank() ||
                                    it == "null"
                            },
                        )
                    }
                if (restored.isEmpty() || restored.any { it.filePath.isBlank() }) return
                tracks = restored
                sourceId = json.optString("sourceId")
                fallback = json.optString("fallbackCoverPath").takeUnless { it.isBlank() || it == "null" }
                p.setMediaItems(
                    tracks.map(::mediaItem),
                    json.optInt("queueIndex").coerceIn(tracks.indices),
                    json.optLong("positionMs").coerceAtLeast(0),
                )
                p.playWhenReady = false
                p.prepare()
            }
        }
    }
