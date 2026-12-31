@file:Suppress("MagicNumber")

package ru.zpotify

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class HomeDrawerTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var controller: HomeDrawerController

    private fun setContent() {
        composeRule.setContent {
            val controllerLocal = rememberHomeDrawerController()
            controller = controllerLocal
            val drawerWidth = 300.dp
            val drawerWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) { drawerWidth.toPx() }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .homeDrawerGestures(
                            controller = controllerLocal,
                            drawerWidthPx = drawerWidthPx,
                            enabled = true,
                            reducedMotion = false,
                        ),
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(drawerWidth)
                            .fillMaxHeight()
                            .background(Color.DarkGray)
                            .testTag("drawerPanel"),
                )
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationX = controllerLocal.offsetPx }
                            .background(Color.Blue)
                            .testTag("homeContent"),
                )
            }
        }
    }

    @Test
    fun dragFromMiddleOfScreenMovesHomeAndDrawerTogetherAndOpensOnRelease() {
        setContent()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag("homeContent").performTouchInput {
            down(Offset(width * 0.55f, height * 0.35f))
            moveBy(Offset(190f, 6f), delayMillis = 40)
        }
        composeRule.waitForIdle()

        val homeLeft =
            composeRule
                .onNodeWithTag("homeContent")
                .getBoundsInRoot()
                .left.value
        val drawerRight =
            composeRule
                .onNodeWithTag("drawerPanel")
                .getBoundsInRoot()
                .right.value
        assertTrue("Home must move with partial drag, was $homeLeft", homeLeft > 120f)
        assertEquals(
            0f,
            composeRule
                .onNodeWithTag("drawerPanel")
                .getBoundsInRoot()
                .left.value,
            1f,
        )
        assertTrue(homeLeft < drawerRight)
        assertTrue(!controller.isOpen)

        composeRule.onNodeWithTag("homeContent").performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(1200)
        composeRule.waitForIdle()

        assertTrue(controller.isOpen)
        val openHomeLeft =
            composeRule
                .onNodeWithTag("homeContent")
                .getBoundsInRoot()
                .left.value
        assertEquals(300.dp.value * composeRule.density.density, openHomeLeft, 2f)
    }

    @Test
    fun smallDragBelowThresholdSpringsBackClosed() {
        setContent()
        composeRule.onNodeWithTag("homeContent").performTouchInput {
            down(Offset(width * 0.5f, height * 0.4f))
            moveBy(Offset(90f, 4f), delayMillis = 40)
            up()
        }
        composeRule.mainClock.advanceTimeBy(1200)
        composeRule.waitForIdle()
        assertEquals(0f, controller.offsetPx, 1f)
        assertTrue(!controller.isOpen)
    }

    @Test
    fun verticalDragDoesNotOpenDrawer() {
        setContent()
        composeRule.onNodeWithTag("homeContent").performTouchInput {
            down(Offset(width * 0.5f, height * 0.5f))
            moveBy(Offset(20f, -350f), delayMillis = 40)
            up()
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        assertEquals(0f, controller.offsetPx, 1f)
    }
}
