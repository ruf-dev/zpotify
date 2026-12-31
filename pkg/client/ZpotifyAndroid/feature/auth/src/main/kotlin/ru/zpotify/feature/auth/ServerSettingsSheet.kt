package ru.zpotify.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.core.data.ServerConfig
import ru.zpotify.designsystem.ZpotifyActionButton
import ru.zpotify.designsystem.ZpotifyTextField
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing

@Suppress("LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSettingsSheet(
    onDismiss: () -> Unit,
    onServerSaved: (ServerConfig) -> Unit = {},
    viewModel: ServerSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.savedTick) {
        if (state.savedTick > 0) {
            onServerSaved(state.currentServer)
            onDismiss()
        }
    }
    val invalidMessage = stringResource(R.string.server_invalid_address)
    val unreachableMessage = stringResource(R.string.server_unreachable)
    val errorMessage =
        when (state.error) {
            ServerSettingsError.InvalidAddress -> invalidMessage
            ServerSettingsError.Unreachable -> unreachableMessage
            null -> null
        }

    ModalBottomSheet(
        onDismissRequest = { if (!state.testing) onDismiss() },
        containerColor = BrandColors.ColorBgSecondary,
        contentColor = BrandColors.ColorFgPrimary,
        modifier = Modifier.testTag("serverSettingsSheet"),
    ) {
        BackHandler(enabled = true) {
            if (!state.testing) onDismiss()
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = BrandSpacing.Space5)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = BrandSpacing.Space5),
        ) {
            Text(
                text = stringResource(R.string.server_settings_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = BrandColors.ColorFgPrimary,
            )
            Spacer(Modifier.height(BrandSpacing.Space2))
            Text(
                text = stringResource(R.string.server_settings_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = BrandColors.ColorFgSecondary,
            )
            Spacer(Modifier.height(BrandSpacing.Space4))
            Text(
                text = stringResource(R.string.server_current_label, state.currentServer.origin()),
                style = MaterialTheme.typography.labelMedium,
                color = BrandColors.ColorFgSecondary,
            )
            Spacer(Modifier.height(BrandSpacing.Space2))
            ZpotifyTextField(
                value = state.addressInput,
                onValueChange = viewModel::onAddressChange,
                label = stringResource(R.string.server_address_label),
                enabled = !state.testing,
                error = errorMessage,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.save() }),
                fieldModifier = Modifier.testTag("serverAddressField"),
            )
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = BrandSpacing.Space8)
                        .toggleable(
                            value = state.useTls,
                            enabled = !state.testing,
                            onValueChange = viewModel::onUseTlsChange,
                            role = Role.Switch,
                        ).testTag("serverTlsRow"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.server_tls_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrandColors.ColorFgPrimary,
                )
                Switch(
                    checked = state.useTls,
                    onCheckedChange = null,
                    enabled = !state.testing,
                )
            }
            Spacer(Modifier.height(BrandSpacing.Space3))
            ZpotifyActionButton(
                text = stringResource(R.string.server_connect_button),
                onClick = viewModel::save,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.testing,
                loading = state.testing,
                containerColor = BrandColors.ColorFgAccent,
                contentColor = BrandColors.ColorFgWhite,
                testTag = "serverSaveButton",
                cornerRadius = BrandShape.BorderRadiusPill,
            )
            Spacer(Modifier.height(BrandSpacing.Space2))
            TextButton(
                onClick = viewModel::fillOfficialDefault,
                enabled = !state.testing,
                modifier = Modifier.fillMaxWidth().testTag("serverOfficialButton"),
            ) {
                Text(
                    text = stringResource(R.string.server_use_official, state.defaultServer.origin()),
                    color = BrandColors.ColorFgSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
