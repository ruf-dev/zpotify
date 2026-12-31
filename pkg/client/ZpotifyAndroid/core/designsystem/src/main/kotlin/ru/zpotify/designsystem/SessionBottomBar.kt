package ru.zpotify.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.designsystem.R
import ru.zpotify.designsystem.tokens.BrandColors

@Composable
fun SessionBottomBar(
    user: FavoritesUser?,
    userLoading: Boolean,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onHome: () -> Unit,
    onSearch: (() -> Unit)? = null,
    onDownloads: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
) {
    val shell = LocalShellActions.current
    val effectiveSettings = onSettings ?: shell?.openSettings
    val searchBoundsState = LocalSearchButtonBounds.current
    val appUpdateState = LocalAppUpdateUi.current
    val appUpdateActions = LocalAppUpdateActions.current
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(SessionNavigationColor)
            .drawBehind {
                drawLine(
                    color = BrandColors.ColorBorder,
                    start = Offset.Zero,
                    end = Offset(size.width, 0f),
                    strokeWidth = SessionSizes.Hairline.toPx(),
                )
            },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(SessionSizes.BottomBarHeight)
                    .padding(horizontal = SessionSizes.HorizontalPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val brandInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onHome,
                interactionSource = brandInteraction,
                modifier =
                    Modifier
                        .sessionPressScale(brandInteraction)
                        .size(SessionSizes.TouchTarget)
                        .testTag("homeBrand"),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_zpotify_logo),
                    contentDescription = stringResource(R.string.session_home_logo),
                    modifier = Modifier.size(SessionSizes.BottomBrand).clip(CircleShape),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(SessionSizes.Zero),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onSearch != null) {
                    val searchDescription = stringResource(R.string.session_search)
                    IconButton(
                        onClick = onSearch,
                        modifier =
                            Modifier
                                .size(SessionSizes.TouchTarget)
                                .onGloballyPositioned { coords -> searchBoundsState.value = coords.boundsInWindow() }
                                .semantics { contentDescription = searchDescription }
                                .testTag("searchButton"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = searchDescription,
                            tint = BrandColors.ColorFgWhite,
                        )
                    }
                }
                Box {
                    val menuDescription = stringResource(R.string.session_user_menu)
                    val menuInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = { expanded = !expanded },
                        interactionSource = menuInteraction,
                        modifier =
                            Modifier
                                .sessionPressScale(menuInteraction)
                                .size(SessionSizes.TouchTarget)
                                .semantics { contentDescription = menuDescription }
                                .testTag("userMenu"),
                    ) {
                        SessionAvatarSlot(user, userLoading, appUpdateState)
                    }
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        offset = DpOffset(x = SessionSizes.Zero, y = -SessionSizes.MenuOffset),
                        modifier =
                            Modifier
                                .width(SessionSizes.MenuWidth)
                                .clip(RoundedCornerShape(SessionSizes.MenuRadius))
                                .background(BrandColors.ColorBgSecondary)
                                .border(
                                    SessionSizes.Hairline,
                                    BrandColors.ColorBorderBright,
                                    RoundedCornerShape(SessionSizes.MenuRadius),
                                ).semantics { testTagsAsResourceId = true }
                                .testTag("userMenuContent"),
                        shape = RoundedCornerShape(SessionSizes.MenuRadius),
                        containerColor = BrandColors.ColorBgSecondary,
                        tonalElevation = SessionSizes.Zero,
                        shadowElevation = SessionSizes.MenuShadow,
                    ) {
                        androidx.activity.compose.BackHandler(onBack = { expanded = false })
                        if (appUpdateState != null && appUpdateState.visible && appUpdateActions != null) {
                            SessionUpdateMenuItem(
                                state = appUpdateState,
                                onClick = {
                                    expanded = false
                                    appUpdateActions.onClick()
                                },
                            )
                        }
                        if (effectiveSettings != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.session_settings)) },
                                onClick = {
                                    expanded = false
                                    effectiveSettings()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = null,
                                        tint = BrandColors.ColorFgSecondary,
                                    )
                                },
                                modifier = Modifier.testTag("settingsMenuItem"),
                            )
                        }
                        if (onDownloads != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.session_downloads)) },
                                onClick = {
                                    expanded = false
                                    onDownloads()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        tint = BrandColors.ColorFgSecondary,
                                    )
                                },
                                modifier = Modifier.testTag("downloadsMenuItem"),
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.session_logout)) },
                            enabled = !loggingOut,
                            onClick = {
                                expanded = false
                                onLogout()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = null,
                                    tint = BrandColors.ColorFgSecondary,
                                )
                            },
                            trailingIcon = {
                                if (loggingOut) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(SessionSizes.Progress),
                                        color = BrandColors.ColorFgAccent,
                                    )
                                }
                            },
                            modifier = Modifier.testTag("logout"),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun SessionAvatarSlot(
    user: FavoritesUser?,
    userLoading: Boolean,
    appUpdateState: AppUpdateUiState?,
) {
    Box(contentAlignment = Alignment.Center) {
        when {
            userLoading && user == null -> {
                ShimmerBlock(
                    modifier = Modifier.size(SessionSizes.Avatar),
                    shape = CircleShape,
                )
            }

            else -> {
                SessionUserAvatar(user)
            }
        }
        val downloadProgress = appUpdateState?.progressPercent
        if (appUpdateState?.downloading == true && downloadProgress != null) {
            CircularProgressIndicator(
                progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.size(SessionSizes.AvatarProgressRing),
                color = BrandColors.ColorFgAccent,
                strokeWidth = SessionSizes.Hairline * 2,
            )
        }
    }
}

@Composable
private fun SessionUpdateMenuItem(
    state: AppUpdateUiState,
    onClick: () -> Unit,
) {
    val percent = state.progressPercent ?: 0
    DropdownMenuItem(
        text = {
            Text(
                if (state.downloading) {
                    stringResource(R.string.session_update_downloading, percent)
                } else {
                    stringResource(R.string.session_update_app)
                },
            )
        },
        onClick = onClick,
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = BrandColors.ColorFgSecondary,
            )
        },
        modifier = Modifier.testTag("appUpdateMenuItem"),
    )
}

@Composable
private fun SessionUserAvatar(user: FavoritesUser?) {
    var imageFailed by remember(user?.pictureUrl) { mutableStateOf(false) }
    Box(
        modifier =
            Modifier
                .size(SessionSizes.Avatar)
                .clip(CircleShape)
                .background(BrandColors.ColorBgAccent)
                .border(SessionSizes.Hairline, BrandColors.ColorBorderLight, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            user == null || user.username.isEmpty() -> {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = BrandColors.ColorFgSecondary,
                )
            }

            !user.pictureUrl.isNullOrBlank() && !imageFailed -> {
                AsyncImage(
                    model = user.pictureUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onError = { imageFailed = true },
                )
            }

            else -> {
                GeneratedAvatar(user.username, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun Modifier.sessionPressScale(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) SESSION_PRESSED_SCALE else 1f,
        animationSpec = motionSpec(LocalReducedMotion.current, SESSION_PRESS_DURATION_MS),
        label = "sessionPressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private object SessionSizes {
    val Zero = 0.dp
    val Hairline = 1.dp
    val BottomBarHeight = 54.dp
    val BottomBrand = 32.dp
    val Avatar = 40.dp
    val AvatarProgressRing = 48.dp
    val LeadingIconSlot = 24.dp
    val MenuWidth = 184.dp
    val MenuRadius = 16.dp
    val MenuShadow = 8.dp
    val MenuOffset = 6.dp
    val Progress = 16.dp
    val TouchTarget = 48.dp
    val HorizontalPadding = 24.dp
}

private val SessionNavigationColor = Color.Black.copy(alpha = 0.92f)
private const val SESSION_PRESSED_SCALE = 0.96f
private const val SESSION_PRESS_DURATION_MS = 100
