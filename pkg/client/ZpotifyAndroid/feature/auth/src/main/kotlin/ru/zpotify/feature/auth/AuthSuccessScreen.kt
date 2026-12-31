package ru.zpotify.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import ru.zpotify.designsystem.BrandMark
import ru.zpotify.designsystem.Entrance
import ru.zpotify.designsystem.ZpotifyActionButton
import ru.zpotify.designsystem.ZpotifySizes
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing

@Composable
fun AuthSuccessScreen(
    modifier: Modifier = Modifier,
    onLogout: () -> Unit = {},
    loggingOut: Boolean = false,
) {
    AuthScreenContainer(modifier) {
        Entrance(modifier = Modifier.align(Alignment.Center)) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(BrandSpacing.Space5),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BrandMark()
                Spacer(Modifier.height(BrandSpacing.Space6))
                Surface(
                    modifier = Modifier.size(ZpotifySizes.SuccessIcon),
                    shape = CircleShape,
                    color = BrandColors.ColorSuccess.copy(alpha = 0.15f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.padding(BrandSpacing.Space4),
                        tint = BrandColors.ColorSuccess,
                    )
                }
                Spacer(Modifier.height(BrandSpacing.Space4))
                Text(
                    text = stringResource(R.string.success_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(BrandSpacing.Space2))
                Text(
                    text = stringResource(R.string.success_message),
                    style = MaterialTheme.typography.bodyLarge,
                    color = BrandColors.ColorFgSecondary,
                )
                Spacer(Modifier.height(BrandSpacing.Space6))
                ZpotifyActionButton(
                    text = stringResource(R.string.logout),
                    onClick = onLogout,
                    modifier = Modifier.width(ZpotifySizes.AuthControlsWidth),
                    loading = loggingOut,
                    containerColor = BrandColors.ColorBgBase,
                    contentColor = BrandColors.ColorFgPrimary,
                    borderColor = BrandColors.ColorFgTertiary,
                    cornerRadius = BrandShape.BorderRadiusPill,
                    testTag = "logoutButton",
                )
            }
        }
    }
}
