package com.kpoplibrary.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.data.FavoriteState

internal fun ScalingLazyListScope.favoriteControls(
    title: String,
    type: String,
    state: FavoriteState?,
    onAdd: () -> Unit,
    onRemove: (confirmedBias: Boolean) -> Unit,
    onBiasChange: (Boolean) -> Unit
) {
    val saved = state == FavoriteState.FAVORITE || state == FavoriteState.BIAS
    val isBias = state == FavoriteState.BIAS
    item(key = "detail-fav-btn") {
        val context = LocalContext.current
        val haptics = LocalHapticEnabled.current
        val intensity = LocalHapticIntensity.current
        var confirming by remember(state, type, title) { mutableStateOf(false) }
        KPopCardButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = state != null,
            onClick = {
                when (state) {
                    FavoriteState.NONE -> {
                        AppHaptics.confirm(context, intensity, haptics)
                        onAdd()
                    }
                    FavoriteState.FAVORITE -> {
                        AppHaptics.toggle(context, false, intensity, haptics)
                        onRemove(false)
                    }
                    FavoriteState.BIAS -> confirming = true
                    null -> Unit
                }
            }
        ) {
            Text(
                text = if (saved) "★ 已收藏" else "☆ 收藏",
                style = MaterialTheme.typography.labelMedium,
                color = if (saved) MaterialTheme.colorScheme.primary else Color.White
            )
        }
        if (isBias) {
            AlertDialog(
                visible = confirming,
                onDismissRequest = { confirming = false },
                title = { Text("取消收藏？") },
                text = { Text("也会取消 ${title} 的本命标记。") },
                dismissButton = {
                    AlertDialogDefaults.DismissButton(onClick = { confirming = false }) { Text("保留") }
                },
                confirmButton = {
                    AlertDialogDefaults.ConfirmButton(onClick = {
                        confirming = false
                        AppHaptics.toggle(context, false, intensity, haptics)
                        onRemove(true)
                    }) { Text("移除") }
                }
            )
        }
    }
    if (saved && (type == "artist" || type == "group")) {
        item(key = "detail-bias-btn") {
            val context = LocalContext.current
            val haptics = LocalHapticEnabled.current
            val intensity = LocalHapticIntensity.current
            KPopCardButton(
                modifier = Modifier.fillMaxWidth().semantics {
                    stateDescription = if (isBias) "已设为本命，点按取消本命" else "未设为本命"
                },
                colors = if (isBias) KPopCardDefaults.buttonColors(containerColor = ThemeColor.PINK.primaryContainer)
                    else KPopCardDefaults.buttonColors(),
                onClick = {
                    AppHaptics.toggle(context, !isBias, intensity, haptics)
                    onBiasChange(!isBias)
                }
            ) {
                Text(
                    text = if (isBias) "♥ 我的本命" else "♡ 设为本命",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isBias) ThemeColor.PINK.onPrimaryContainer else ThemeColor.PINK.primary
                )
            }
        }
    }
}
