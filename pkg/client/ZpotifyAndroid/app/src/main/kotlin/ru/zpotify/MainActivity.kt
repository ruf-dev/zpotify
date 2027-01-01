package ru.zpotify

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.designsystem.ZpotifyTheme
import ru.zpotify.feature.auth.TelegramLoginController
import ru.zpotify.feature.player.CrossPlayViewModel
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var telegramLoginController: TelegramLoginController

    @Inject
    lateinit var playbackController: PlaybackController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            ZpotifyTheme {
                if (!HomeFixture(intent) && !PlaylistFixture(intent)) {
                    val crossPlayViewModel: CrossPlayViewModel = hiltViewModel()
                    ZpotifyApp(
                        onSong = {},
                        playbackController = playbackController,
                        crossPlayViewModel = crossPlayViewModel,
                    )
                }
            }
        }
        consumeTelegramIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeTelegramIntent(intent)
    }

    private fun consumeTelegramIntent(callbackIntent: Intent) {
        if (!telegramLoginController.handleIntent(callbackIntent)) return
        callbackIntent.data = null
        callbackIntent.action = Intent.ACTION_MAIN
        setIntent(Intent(Intent.ACTION_MAIN))
    }
}
