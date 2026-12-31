package ru.zpotify.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import ru.zpotify.core.designsystem.R
import ru.zpotify.designsystem.tokens.BrandColors

@Composable
fun ZpotifyOrbitalBackground(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .clipToBounds(),
    ) {
        EdgeEntrance(
            edge = EntranceEdge.Right,
            modifier = Modifier.align(Alignment.TopEnd),
            delayMillis = ZpotifyMotion.ORBIT_TOP_DELAY,
            fade = false,
        ) {
            OrbitalOrb(
                modifier =
                    Modifier
                        .requiredSize(TOP_ORB_SIZE)
                        .offset(x = TOP_ORB_OFFSET_X, y = TOP_ORB_OFFSET_Y),
            )
        }
        EdgeEntrance(
            edge = EntranceEdge.Left,
            modifier = Modifier.align(Alignment.TopStart),
            delayMillis = ZpotifyMotion.ORBIT_MIDDLE_DELAY,
            fade = false,
        ) {
            OrbitalOrb(
                modifier =
                    Modifier
                        .requiredSize(MIDDLE_ORB_SIZE)
                        .offset(x = MIDDLE_ORB_OFFSET_X, y = MIDDLE_ORB_OFFSET_Y),
            )
        }
        EdgeEntrance(
            edge = EntranceEdge.Bottom,
            modifier = Modifier.align(Alignment.BottomStart),
            delayMillis = ZpotifyMotion.ORBIT_BOTTOM_DELAY,
            fade = false,
        ) {
            OrbitalOrb(
                modifier =
                    Modifier
                        .requiredSize(BOTTOM_ORB_SIZE)
                        .offset(x = BOTTOM_ORB_OFFSET_X, y = BOTTOM_ORB_OFFSET_Y),
            )
        }
    }
}

@Composable
private fun OrbitalOrb(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_orbital_orb),
        contentDescription = null,
        modifier = modifier,
    )
}

private val TOP_ORB_SIZE = 340.dp
private val TOP_ORB_OFFSET_X = 150.dp
private val TOP_ORB_OFFSET_Y = (-150).dp
private val MIDDLE_ORB_SIZE = 220.dp
private val MIDDLE_ORB_OFFSET_X = (-150).dp
private val MIDDLE_ORB_OFFSET_Y = 170.dp
private val BOTTOM_ORB_SIZE = 340.dp
private val BOTTOM_ORB_OFFSET_X = (-180).dp
private val BOTTOM_ORB_OFFSET_Y = 170.dp
