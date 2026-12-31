package com.kpoplibrary.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.ui.AppHaptics
import com.kpoplibrary.ui.AppPreferences
import com.kpoplibrary.ui.CardBackgroundColor
import com.kpoplibrary.ui.CardBorderColor
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.SettingsBackButton
import com.kpoplibrary.ui.TopSpotlightBackground
import com.kpoplibrary.ui.wearMarquee
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
internal fun HomeOrderScreen(prefs: AppPreferences, back: () -> Unit) {
    val context = LocalContext.current
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val rotary = if (prefs.rotaryEnabled) {
        Modifier.requestFocusOnHierarchyActive().rotaryScrollable(
            behavior = RotaryScrollableDefaults.behavior(
                scrollableState = list, hapticFeedbackEnabled = prefs.hapticEnabled,
            ),
            focusRequester = focus,
        )
    } else Modifier

    fun move(from: HomeFeature, to: HomeFeature): Boolean {
        val changed = prefs.homeLayout.move(from, to)
        if (changed == prefs.homeLayout) return false
        prefs.persistHomeLayout(changed)
        AppHaptics.tick(context, prefs.hapticIntensity, prefs.hapticEnabled)
        return true
    }

    val drag = rememberReorderableLazyListState(list) { from, to ->
        val source = HomeFeature.entries.firstOrNull { it.id == from.key }
        val target = HomeFeature.entries.firstOrNull { it.id == to.key }
        if (source != null && target != null) move(source, target)
    }
    val layout = prefs.homeLayout
    val colors = MaterialTheme.colorScheme
    ScreenScaffold(
        scrollState = list,
        contentPadding = PaddingValues(start = 10.dp, top = 26.dp, end = 10.dp, bottom = 32.dp),
    ) { padding ->
        TopSpotlightBackground(prefs.themeColor) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().then(rotary),
                state = list,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "title") {
                    Text(
                        "功能排序与显隐", style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.fillMaxWidth(.76f), textAlign = TextAlign.Center,
                    )
                }
                item(key = "hint") {
                    Text("点名称显隐 · 拖手柄排序",
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant)
                }
                itemsIndexed(layout.order, key = { _, feature -> feature.id }) { index, feature ->
                    val label = stringResource(feature.title)
                    val shown = feature !in layout.hidden
                    val tint = if (shown) colors.primary else colors.onSurfaceVariant
                    ReorderableItem(
                        state = drag, key = feature.id,
                        animateItemModifier = if (prefs.animations) Modifier.animateItem() else Modifier,
                    ) { dragging ->
                        KPopCard(
                            modifier = Modifier.fillMaxWidth().longPressDraggableHandle(),
                            innerPaddingValues = PaddingValues(horizontal = 6.dp),
                            borderColor = if (dragging) colors.primary else CardBorderColor,
                            backgroundColor = if (dragging) colors.surfaceContainerHigh else CardBackgroundColor,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.weight(1f).heightIn(min = 48.dp)
                                        .toggleable(value = shown, role = Role.Switch) { enabled ->
                                            prefs.persistHomeLayout(prefs.homeLayout.toggle(feature))
                                            AppHaptics.toggle(context, enabled, prefs.hapticIntensity, prefs.hapticEnabled)
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        Modifier.size(23.dp).background(tint.copy(alpha = .14f), RoundedCornerShape(7.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text((index + 1).toString().padStart(2, '0'), style = MaterialTheme.typography.labelSmall, color = tint)
                                    }
                                    Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                                            fontWeight = FontWeight.Bold, modifier = Modifier.wearMarquee(),
                                            color = if (shown) Color.White else colors.onSurfaceVariant)
                                        Text(if (shown) "已显示" else "已隐藏", style = MaterialTheme.typography.bodySmall, color = tint)
                                    }
                                }
                                Box(
                                    Modifier.size(width = 36.dp, height = 48.dp)
                                        .draggableHandle()
                                        .semantics {
                                            contentDescription = "移动$label"
                                            customActions = buildList {
                                                layout.order.getOrNull(index - 1)?.let { previous ->
                                                    add(CustomAccessibilityAction("上移") { move(feature, previous) })
                                                }
                                                layout.order.getOrNull(index + 1)?.let { next ->
                                                    add(CustomAccessibilityAction("下移") { move(feature, next) })
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_settings_drag), null, tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
                item(key = "reset") {
                    KPopCardButton(
                        modifier = Modifier.fillMaxWidth(), enabled = layout != HomeLayout(),
                        onClick = { prefs.persistHomeLayout(HomeLayout()) },
                    ) {
                        Text("恢复默认布局", style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
                item(key = "back") { SettingsBackButton("返回首页管理", back) }
            }
        }
    }
}
