package com.kpoplibrary.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.SwitchButtonDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.composable
import com.kpoplibrary.R
import com.kpoplibrary.ui.home.HomeOrderScreen
import com.kpoplibrary.ui.home.HomeSettingsScreen
import kotlinx.coroutines.flow.StateFlow

internal enum class ScreenMode(val label: String, val shortLabel: String) {
    AUTO("自动检测", "自动"), ROUND("圆屏模式", "圆屏"), SQUARE("方屏模式", "方屏");

    fun isRound(deviceRound: Boolean) = when (this) {
        AUTO -> deviceRound
        ROUND -> true
        SQUARE -> false
    }
}

/** 各分区使用现有的手表导航栈。侧滑和系统返回都只退一级，并恢复目录的滚动位置。 */
internal fun NavGraphBuilder.librarySettings(
    prefs: AppPreferences,
    groupType: StateFlow<String?>,
    back: () -> Unit,
    open: (String) -> Unit,
) {
    composable("settings") {
        val filter by groupType.collectAsStateWithLifecycle()
        SettingsScreen(prefs, filter, back, open)
    }
    composable("settings/appearance") { AppearanceSettingsScreen(prefs, back, open) }
    composable("settings/appearance/screen") { ScreenModeSettings(prefs, back) }
    composable("settings/appearance/size") { SizeSettings(prefs, back) }
    composable("settings/appearance/theme") { ThemeSettings(prefs, back) }
    composable("settings/home") { HomeSettingsScreen(prefs, back) { open("settings/home/order") } }
    composable("settings/home/order") { HomeOrderScreen(prefs, back) }
    composable("settings/content") {
        val filter by groupType.collectAsStateWithLifecycle()
        ContentSettingsScreen(prefs, filter, back)
    }
    composable("settings/interaction") { InteractionSettingsScreen(prefs, back) }
}

private val filterChoices = listOf(null to "全部", "GIRL" to "仅女团", "BOY" to "仅男团")

@Composable
internal fun SettingsScreen(prefs: AppPreferences, groupType: String?, back: () -> Unit, open: (String) -> Unit) {
    val siTitle = stringResource(R.string.si_settings_title)
    val siSubtitle = stringResource(R.string.si_settings_subtitle)
    val aboutTitle = stringResource(R.string.about_title)
    val scope = filterChoices.firstOrNull { it.first == groupType }?.second ?: "全部"
    WearList(state = rememberHeaderListState()) {
        item(key = "settings-title") { ListHeader { Text("设置", style = MaterialTheme.typography.titleMedium) } }
        fun section(route: String, @DrawableRes icon: Int, title: String, subtitle: String) {
            item(key = route) { SettingsModuleButton(icon, title, subtitle) { open(route) } }
        }
        val screen = prefs.screenMode.shortLabel
        section("settings/appearance", R.drawable.ic_settings_display, "外观与显示",
            "$screen · ${prefs.scale} · ${prefs.themeColor.label}")
        section("settings/home", R.drawable.ic_settings_home, "首页管理",
            if (prefs.homeGreeting) "排序、显隐与问候" else "首页问候已关闭")
        val generation = if (prefs.generationInternational) "国际五代" else "中国粉圈六代"
        section("settings/content", R.drawable.ic_settings_filter, "内容筛选", "$scope · $generation")
        section("settings/interaction", R.drawable.ic_settings_haptics, "交互与触感", "表冠滚动与振动反馈")
        section("si_settings", R.drawable.ic_settings_si, siTitle, siSubtitle)
        section("database_management", R.drawable.ic_settings_data, "数据库管理", "导入或导出资料")
        section("about", R.drawable.ic_settings_about, aboutTitle, "版本与开源许可")
        item(key = "settings-back") { SettingsBackButton("返回首页", back) }
    }
}

@Composable
internal fun SettingsModuleButton(@DrawableRes icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showIcon = maxWidth >= 54.dp + with(LocalDensity.current) { 90.sp.toDp() }
        KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
            if (showIcon) {
                Icon(
                    painter = painterResource(icon), contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            CompactCardLabels(
                title = title,
                subtitle = subtitle,
                heading = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                align = if (showIcon) TextAlign.Start else TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun SettingsSection(
    title: String,
    back: () -> Unit,
    backLabel: String = "返回设置",
    content: ScalingLazyListScope.() -> Unit,
) {
    WearList(state = rememberHeaderListState()) {
        item(key = "title") { ListHeader { Text(title, style = MaterialTheme.typography.titleMedium) } }
        content()
        item(key = "back") { SettingsBackButton(backLabel, back) }
    }
}

@Composable
internal fun SettingsBackButton(label: String, back: () -> Unit) {
    val context = LocalContext.current
    val enabled = LocalHapticEnabled.current
    val intensity = LocalHapticIntensity.current
    CompositionLocalProvider(LocalHapticEnabled provides false) {
        KPopCardButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                AppHaptics.back(context, intensity, enabled)
                back()
            },
            colors = KPopCardDefaults.buttonColors(containerColor = Color.Transparent),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun ScalingLazyListScope.sectionLabel(text: String) {
    item(key = text) { ListHeader { Text(text, style = MaterialTheme.typography.titleSmall) } }
}

@Composable
internal fun AppearanceSettingsScreen(prefs: AppPreferences, back: () -> Unit, open: (String) -> Unit) {
    SettingsSection("外观与显示", back) {
        item(key = "screen") {
            SettingsModuleButton(R.drawable.ic_settings_screen, "屏幕形态", prefs.screenMode.label) {
                open("settings/appearance/screen")
            }
        }
        item(key = "size") {
            SettingsModuleButton(R.drawable.ic_settings_size, "显示大小", prefs.scale) {
                open("settings/appearance/size")
            }
        }
        item(key = "theme") {
            SettingsModuleButton(R.drawable.ic_settings_display, "主题颜色", prefs.themeColor.label) {
                open("settings/appearance/theme")
            }
        }
        item(key = "animation") {
            SettingToggle("启用动画", prefs.animations, prefs::persistAnimations)
        }
        item(key = "scaling") {
            SettingToggle("圆屏缩放", prefs.listScaling, prefs::persistListScaling)
        }
        item(key = "keep-screen") {
            SettingToggle("保持亮屏", prefs.keepScreenOn, prefs::persistKeepScreenOn)
        }
        item(key = "keep-screen-note") {
            Text(
                "保持亮屏仅在使用应用时生效，会增加耗电。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun ScreenModeSettings(prefs: AppPreferences, back: () -> Unit) {
    SettingsSection("屏幕形态", back, "返回外观与显示") {
        for (mode in ScreenMode.entries) {
            item(key = mode.name) {
                SettingChoice(mode.label, prefs.screenMode == mode) { prefs.persistScreenMode(mode) }
            }
        }
    }
}

@Composable
internal fun SizeSettings(prefs: AppPreferences, back: () -> Unit) {
    SettingsSection("显示大小", back, "返回外观与显示") {
        for (size in listOf("小", "标准", "大")) {
            item(key = size) { SettingChoice(size, prefs.scale == size) { prefs.persistScale(size) } }
        }
    }
}

@Composable
internal fun ThemeSettings(prefs: AppPreferences, back: () -> Unit) {
    SettingsSection("主题颜色", back, "返回外观与显示") {
        for (theme in ThemeColor.entries) {
            item(key = theme.name) {
                SettingChoice(theme.label, prefs.themeColor == theme, theme.primary) { prefs.persistThemeColor(theme) }
            }
        }
    }
}

@Composable
internal fun ContentSettingsScreen(prefs: AppPreferences, groupType: String?, back: () -> Unit) {
    SettingsSection("内容筛选", back) {
        sectionLabel("团体范围")
        for ((type, label) in filterChoices) {
            item(key = "scope-$label") { SettingChoice(label, groupType == type) { prefs.persistFilter(label) } }
        }
        item(key = "scope-note") {
            Text(
                "按所属团体筛选。仅看男团或女团时，混团及无团艺人会隐藏。SI 资讯也会沿用此范围。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        sectionLabel("世代划分")
        item(key = "generation-cn") {
            SettingChoice("中国粉圈（六代）", !prefs.generationInternational) { prefs.persistGenerationStandard("CN") }
        }
        item(key = "generation-intl") {
            SettingChoice("国际（五代）", prefs.generationInternational) { prefs.persistGenerationStandard("INTL") }
        }
    }
}

@Composable
internal fun InteractionSettingsScreen(prefs: AppPreferences, back: () -> Unit) {
    val context = LocalContext.current
    SettingsSection("交互与触感", back) {
        item(key = "rotary") { SettingToggle("表冠滚动", prefs.rotaryEnabled, prefs::persistRotaryEnabled) }
        item(key = "haptics") {
            SettingToggle("触觉反馈", prefs.hapticEnabled, prefs::persistHapticEnabled, feedbackSwitch = true)
        }
        if (prefs.hapticEnabled) {
            sectionLabel("触觉强度")
            for (intensity in HapticIntensity.entries) {
                item(key = "strength-$intensity") {
                    // 只播放所选强度的预览，避免与按钮点击振动叠加。
                    CompositionLocalProvider(LocalHapticEnabled provides false) {
                        SettingChoice(intensity.displayName, prefs.hapticIntensity == intensity) {
                            prefs.persistHapticIntensity(intensity)
                            AppHaptics.preview(context, intensity)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingChoice(label: String, active: Boolean, swatch: Color? = null, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    KPopCardButton(
        modifier = Modifier.fillMaxWidth().semantics {
            role = Role.RadioButton
            selected = active
        },
        colors = KPopCardDefaults.buttonColors(containerColor = if (active) accent.copy(alpha = .18f) else CardBackgroundColor),
        border = if (active) BorderStroke(1.2.dp, accent) else KPopCardDefaults.borderStroke,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (swatch != null) {
                Box(Modifier.size(12.dp).background(swatch, CircleShape))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun SettingToggle(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    feedbackSwitch: Boolean = false,
) {
    val context = LocalContext.current
    val haptics = LocalHapticEnabled.current
    val intensity = LocalHapticIntensity.current
    val accent = MaterialTheme.colorScheme.primary
    val interaction = remember { MutableInteractionSource() }
    val border = if (checked) BorderStroke(1.2.dp, accent) else KPopCardDefaults.borderStroke
    SwitchButton(
        checked = checked,
        onCheckedChange = { next ->
            AppHaptics.toggle(context, next, intensity, if (feedbackSwitch) next else haptics)
            onChange(next)
        },
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        colors = SwitchButtonDefaults.switchButtonColors(
            checkedContainerColor = accent.copy(alpha = .18f),
            uncheckedContainerColor = CardBackgroundColor,
            checkedContentColor = Color.White,
            uncheckedContentColor = Color.White,
        ),
        modifier = Modifier.fillMaxWidth().wearPressFeedback(interaction)
            .border(border, SwitchButtonDefaults.switchButtonShape),
        interactionSource = interaction,
    )
}
