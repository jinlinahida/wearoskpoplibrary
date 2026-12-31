package com.kpoplibrary.ui.si

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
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
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.abs

@Composable
fun SiPairingScreen(
    vm: SiSettingsViewModel,
    targetId: UUID?,
    onDone: () -> Unit,
) {
    val state by vm.pairingState.collectAsStateWithLifecycle()
    val matrix = (state as? SiPairingUiState.Ready)?.qrCode
    var qrSize by remember(matrix) { mutableFloatStateOf(.8f) }

    LaunchedEffect(targetId) { vm.startPairing(targetId) }
    DisposableEffect(targetId) {
        onDispose { vm.stopPairing(resetState = false) }
    }

    WearList(scaleItems = false) {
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
                        PairingQr(current.qrCode, qrSize) { qrSize = it }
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
private fun PairingQr(matrix: com.google.zxing.common.BitMatrix, slider: Float, onSizeChange: (Float) -> Unit) {
    val config = LocalConfiguration.current
    val physicalDensity = LocalContext.current.resources.displayMetrics.density
    val density = LocalDensity.current
    val screenPx = min(config.screenWidthDp, config.screenHeightDp) * physicalDensity
    val screenLimit = if (config.isScreenRound) (screenPx - 8f * physicalDensity) / sqrt(2f)
        else screenPx - 8f * physicalDensity
    BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val availablePx = min(screenLimit, with(density) { maxWidth.toPx() }).toInt()
        val moduleSizes = (0..4).map { ((availablePx * (.6f + it * .1f)) / matrix.width).toInt() }
            .filter { it > 0 }.distinct()
        if (moduleSizes.isEmpty()) {
            Text("屏幕空间不足，无法显示二维码")
        } else {
            val selected = moduleSizes.indices.minBy { abs(moduleSizes[it] * matrix.width - availablePx * slider) }
            val codePx = moduleSizes[selected] * matrix.width
            val area = with(density) { availablePx.toDp() }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(area), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(with(density) { codePx.toDp() }).semantics {
                        contentDescription = "配对二维码"
                    }) {
                        val step = moduleSizes[selected].toFloat()
                        drawRect(Color.White)
                        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                            if (matrix[x, y]) drawRect(Color.Black, Offset(x * step, y * step), Size(step, step))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("小")
                    val update: (Float, Float) -> Unit = { x, width ->
                        onSizeChange(.6f + .4f * (x / width).coerceIn(0f, 1f))
                    }
                    Canvas(
                        Modifier.weight(1f).height(40.dp)
                            .semantics {
                                contentDescription = "二维码大小"
                                progressBarRangeInfo = ProgressBarRangeInfo(slider, .6f..1f, (moduleSizes.size - 2).coerceAtLeast(0))
                                setProgress { onSizeChange(it.coerceIn(.6f, 1f)); true }
                            }
                            .pointerInput(moduleSizes.size) {
                                detectTapGestures { update(it.x, size.width.toFloat()) }
                            }
                            .pointerInput(moduleSizes.size) {
                                detectHorizontalDragGestures { change, _ ->
                                    update(change.position.x, size.width.toFloat())
                                    change.consume()
                                }
                            }
                    ) {
                        drawLine(Color.Gray, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 4.dp.toPx())
                        drawCircle(Color.White, 6.dp.toPx(), Offset(size.width * ((slider - .6f) / .4f), size.height / 2))
                    }
                    Text("大")
                }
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
