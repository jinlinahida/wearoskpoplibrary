package com.kpoplibrary.ui.si

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.WearList
import java.util.UUID

@Composable
fun SiPairingScreen(
    vm: SiSettingsViewModel,
    targetId: UUID?,
    onDone: () -> Unit,
) {
    val state by vm.pairingState.collectAsStateWithLifecycle()

    LaunchedEffect(targetId) { vm.startPairing(targetId) }
    DisposableEffect(targetId) {
        onDispose { vm.stopPairing(resetState = false) }
    }

    WearList {
        item(key = "si-pairing-header") {
            ListHeader { Text(stringResource(R.string.si_pairing_title)) }
        }
        when (val current = state) {
            SiPairingUiState.Idle,
            SiPairingUiState.Starting -> item(key = "si-pairing-starting") {
                MessageCard(stringResource(R.string.si_pairing_starting))
            }

            is SiPairingUiState.Ready -> {
                item(key = "si-pairing-qr") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        current.qrCode?.let { qr ->
                            Image(
                                bitmap = qr,
                                contentDescription = stringResource(R.string.si_pairing_title),
                                modifier = Modifier.size(220.dp).padding(4.dp),
                            )
                        }
                    }
                }
                item(key = "si-pairing-instruction") {
                    MessageCard(
                        stringResource(R.string.si_pairing_instruction) + "\n" +
                            stringResource(R.string.si_pairing_wifi_warning),
                    )
                }
                item(key = "si-pairing-cancel") {
                    KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onDone) {
                        Text(stringResource(R.string.si_cancel))
                    }
                }
            }

            SiPairingUiState.Receiving -> item(key = "si-pairing-receiving") {
                MessageCard(stringResource(R.string.si_pairing_receiving))
            }

            SiPairingUiState.Success -> {
                item(key = "si-pairing-success") {
                    KPopCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(stringResource(R.string.si_pairing_success))
                            Text(
                                stringResource(R.string.si_pairing_success_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item(key = "si-pairing-done") {
                    KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onDone) {
                        Text(stringResource(R.string.si_done))
                    }
                }
            }

            SiPairingUiState.NoNetwork -> item(key = "si-pairing-no-network") {
                ErrorCard(
                    title = stringResource(R.string.si_pairing_no_network),
                    body = stringResource(R.string.si_pairing_no_network_body),
                    onRetry = { vm.startPairing(targetId) },
                    onCancel = onDone,
                )
            }

            SiPairingUiState.Timeout -> item(key = "si-pairing-timeout") {
                ErrorCard(
                    title = stringResource(R.string.si_pairing_timeout),
                    body = stringResource(R.string.si_pairing_timeout_body),
                    onRetry = { vm.startPairing(targetId) },
                    onCancel = onDone,
                )
            }

            SiPairingUiState.SaveFailed -> item(key = "si-pairing-save-failed") {
                ErrorCard(
                    title = stringResource(R.string.si_pairing_save_failed),
                    body = stringResource(R.string.si_pairing_save_failed_body),
                    onRetry = { vm.startPairing(targetId) },
                    onCancel = onDone,
                )
            }

            SiPairingUiState.SecureStorageFailed -> item(key = "si-pairing-secure-failed") {
                ErrorCard(
                    title = stringResource(R.string.si_pairing_secure_failed),
                    body = stringResource(R.string.si_pairing_secure_failed_body),
                    onRetry = { vm.startPairing(targetId) },
                    onCancel = onDone,
                )
            }

            SiPairingUiState.Error -> item(key = "si-pairing-error") {
                ErrorCard(
                    title = stringResource(R.string.si_pairing_error),
                    body = stringResource(R.string.si_pairing_save_failed_body),
                    onRetry = { vm.startPairing(targetId) },
                    onCancel = onDone,
                )
            }
        }
    }
}

@Composable
private fun MessageCard(message: String) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ErrorCard(
    title: String,
    body: String,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onRetry) {
                Text(stringResource(R.string.si_retry))
            }
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onCancel) {
                Text(stringResource(R.string.si_cancel))
            }
        }
    }
}
