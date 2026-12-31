package ru.zpotify.designsystem

import androidx.compose.runtime.staticCompositionLocalOf

data class ShellActions(
    val openSidebar: () -> Unit,
    val openSettings: () -> Unit,
)

val LocalShellActions = staticCompositionLocalOf<ShellActions?> { null }
