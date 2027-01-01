package ru.zpotify.feature.home

internal object HomeReorderMath {
    fun shouldSwapDown(
        offset: Float,
        ownHeight: Float,
        nextHeight: Float,
    ): Boolean = offset > (ownHeight + nextHeight) / 2f

    fun shouldSwapUp(
        offset: Float,
        ownHeight: Float,
        prevHeight: Float,
    ): Boolean = offset < -(ownHeight + prevHeight) / 2f

    fun offsetAfterSwapDown(
        offset: Float,
        nextHeight: Float,
    ): Float = offset - nextHeight

    fun offsetAfterSwapUp(
        offset: Float,
        prevHeight: Float,
    ): Float = offset + prevHeight
}
