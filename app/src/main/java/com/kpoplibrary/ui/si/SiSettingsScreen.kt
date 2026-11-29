package com.kpoplibrary.ui.si

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.si.SiProviderId
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.WearList
import java.util.UUID

@Composable
fun SiSettingsScreen(
    vm: SiSettingsViewModel,
    openPairing: (UUID?) -> Unit,
    openUsage: () -> Unit,
) {
    val state by vm.settingsState.collectAsStateWithLifecycle()
    val testState by vm.testState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<UUID?>(null) }
    DisposableEffect(vm) {
        onDispose { vm.cancelTestConnection() }
    }

    WearList {
        item(key = "si-settings-header") {
            ListHeader { Text(stringResource(R.string.si_settings_title)) }
        }
        item(key = "si-settings-add") {
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = { openPairing(null) }) {
                Text(stringResource(R.string.si_add_config))
            }
        }
        item(key = "si-settings-usage") {
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = openUsage) {
                Text(stringResource(R.string.si_usage_title))
            }
        }
        when (val current = state) {
            SiSettingsUiState.Loading -> item(key = "si-settings-loading") {
                Text(stringResource(R.string.si_pairing_starting))
            }

            SiSettingsUiState.Empty -> item(key = "si-settings-empty") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.si_settings_empty_title))
                        Text(
                            stringResource(R.string.si_settings_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            is SiSettingsUiState.Ready -> current.profiles.forEach { profile ->
                item(key = "si-profile-${profile.profile.id}") {
                    SiProfileCard(
                        item = profile,
                        isActive = profile.profile.id == current.activeProfileId,
                        isTesting = testState == SiTestState.Testing,
                        onSetActive = { vm.setActiveProfile(profile.profile.id) },
                        onRePair = { openPairing(profile.profile.id) },
                        onDelete = { pendingDelete = profile.profile.id },
                        onTest = vm::testConnection,
                        onCancelTest = vm::cancelTestConnection,
                    )
                }
            }

            SiSettingsUiState.Error -> item(key = "si-settings-error") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.si_settings_load_error))
                        KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = vm::retryLoad) {
                            Text(stringResource(R.string.si_retry))
                        }
                    }
                }
            }
        }

        if (state is SiSettingsUiState.Ready && testState != SiTestState.Idle) {
            item(key = "si-test-result") {
                SiTestResultCard(testState)
            }
        }

        pendingDelete?.let { id ->
            item(key = "si-delete-confirm") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.si_delete_confirm))
                        Text(
                            stringResource(R.string.si_delete_confirm_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        KPopCardButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                vm.deleteProfile(id)
                                pendingDelete = null
                            },
                        ) {
                            Text(stringResource(R.string.si_delete))
                        }
                        KPopCardButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { pendingDelete = null },
                        ) {
                            Text(stringResource(R.string.si_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiProfileCard(
    item: SiProfileUi,
    isActive: Boolean,
    isTesting: Boolean,
    onSetActive: () -> Unit,
    onRePair: () -> Unit,
    onDelete: () -> Unit,
    onTest: () -> Unit,
    onCancelTest: () -> Unit,
) {
    val preset = SiProviderPresets.find(item.profile.providerId)
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = preset.displayName + if (isActive) " · ${stringResource(R.string.si_current)}" else "",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = item.profile.model ?: stringResource(R.string.si_default_model),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (item.needsRepair) stringResource(R.string.si_needs_repair) else item.keyHint,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.needsRepair) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isActive && !item.needsRepair) {
                KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onSetActive) {
                    Text(stringResource(R.string.si_set_current))
                }
            }
            if (isActive) {
                if (isTesting) {
                    KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onCancelTest) {
                        Text(stringResource(R.string.si_stop))
                    }
                } else {
                    KPopCardButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !item.needsRepair && item.profile.protocol == SiProtocol.DEEPSEEK_CHAT,
                        onClick = onTest,
                    ) {
                        Text(stringResource(R.string.si_test_connection))
                    }
                }
                if (item.profile.protocol != SiProtocol.DEEPSEEK_CHAT) {
                    Text(
                        stringResource(R.string.si_test_unsupported),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onRePair) {
                Text(stringResource(R.string.si_re_pair))
            }
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onDelete) {
                Text(stringResource(R.string.si_delete))
            }
        }
    }
}

@Composable
private fun SiTestResultCard(state: SiTestState) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (state) {
                SiTestState.Idle -> Unit
                SiTestState.Testing -> Text(stringResource(R.string.si_test_testing))

                is SiTestState.Success -> {
                    Text(stringResource(R.string.si_test_success))
                    Text(
                        "${state.model} · ${state.latencyMs} ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.usage?.let { usage ->
                        Text(
                            "输入 ${usage.inputTokens ?: "—"} / 输出 ${usage.outputTokens ?: "—"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is SiTestState.Error -> {
                    Text(stringResource(R.string.si_test_failed))
                    Text(
                        state.error.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
