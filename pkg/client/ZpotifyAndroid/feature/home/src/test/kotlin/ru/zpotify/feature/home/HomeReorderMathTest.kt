package ru.zpotify.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeReorderMathTest {
    @Test
    fun smallItemSwappingOverLargeNeighborKeepsVisualPositionContinuous() {
        val ownHeight = 200f
        val nextHeight = 600f
        val releaseOffset = 405f
        assertTrue(HomeReorderMath.shouldSwapDown(releaseOffset, ownHeight, nextHeight))

        val baseTopBefore = 0f
        val visualTopBefore = baseTopBefore + releaseOffset
        val baseTopAfter = baseTopBefore + nextHeight
        val offsetAfter = HomeReorderMath.offsetAfterSwapDown(releaseOffset, nextHeight)
        assertEquals(visualTopBefore, baseTopAfter + offsetAfter, 0.001f)
        assertEquals(-195f, offsetAfter, 0.001f)
    }

    @Test
    fun largeItemSwappingOverSmallNeighborKeepsVisualPositionContinuous() {
        val ownHeight = 600f
        val nextHeight = 180f
        val releaseOffset = 395f
        assertTrue(HomeReorderMath.shouldSwapDown(releaseOffset, ownHeight, nextHeight))

        val baseTopAfter = nextHeight
        val offsetAfter = HomeReorderMath.offsetAfterSwapDown(releaseOffset, nextHeight)
        assertEquals(releaseOffset, baseTopAfter + offsetAfter, 0.001f)
    }

    @Test
    fun upwardSwapAdjustsOffsetByPreviousNeighborHeight() {
        val ownHeight = 200f
        val prevHeight = 650f
        assertTrue(HomeReorderMath.shouldSwapUp(-426f, ownHeight, prevHeight))
        assertFalse(HomeReorderMath.shouldSwapUp(-400f, ownHeight, prevHeight))

        val offsetAfter = HomeReorderMath.offsetAfterSwapUp(-426f, prevHeight)
        val baseTopBefore = prevHeight
        val baseTopAfter = 0f
        assertEquals(baseTopBefore + (-426f), baseTopAfter + offsetAfter, 0.001f)
    }

    @Test
    fun afterDownSwapDraggedItemDoesNotImmediatelySwapBackWithoutAdditionalTravel() {
        val ownHeight = 200f
        val nextHeight = 600f
        val offsetAfter = HomeReorderMath.offsetAfterSwapDown(405f, nextHeight)
        assertFalse(HomeReorderMath.shouldSwapUp(offsetAfter, ownHeight, nextHeight))
    }
}
