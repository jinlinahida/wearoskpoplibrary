package com.kpoplibrary.ui.home

import androidx.compose.runtime.Composable
import com.kpoplibrary.R
import com.kpoplibrary.ui.AppPreferences
import com.kpoplibrary.ui.SettingToggle
import com.kpoplibrary.ui.SettingsModuleButton
import com.kpoplibrary.ui.SettingsSection

@Composable
internal fun HomeSettingsScreen(prefs: AppPreferences, back: () -> Unit, openOrder: () -> Unit) {
    SettingsSection("首页管理", back) {
        item(key = "order") {
            SettingsModuleButton(
                R.drawable.ic_settings_order, "功能排序与显隐",
                "已显示 ${prefs.homeLayout.visible.size} / ${HomeFeature.entries.size} 个入口", openOrder,
            )
        }
        item(key = "greeting") { SettingToggle("首页问候", prefs.homeGreeting, prefs::persistHomeGreeting) }
        if (prefs.homeGreeting) {
            item(key = "motion") { SettingToggle("线条动画", prefs.homeMotion, prefs::persistHomeMotion) }
            item(key = "names") { SettingToggle("个性化称呼", prefs.homeNames, prefs::persistHomeNames) }
            item(key = "emoji") { SettingToggle("Emoji", prefs.homeEmoji, prefs::persistHomeEmoji) }
        }
    }
}
