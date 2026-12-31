package ru.zpotify.designsystem

import androidx.compose.runtime.staticCompositionLocalOf

data class AppUpdateUiState(
    val visible: Boolean = false,
    val downloading: Boolean = false,
    val progressPercent: Int? = null,
)

class AppUpdateUiActions(
    val onClick: () -> Unit,
)

val LocalAppUpdateUi = staticCompositionLocalOf<AppUpdateUiState?> { null }
val LocalAppUpdateActions = staticCompositionLocalOf<AppUpdateUiActions?> { null }
