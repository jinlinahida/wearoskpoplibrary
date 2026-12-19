package com.kpoplibrary.ui.home

import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import com.kpoplibrary.ui.AppHaptics
import com.kpoplibrary.ui.AppPreferences

internal fun ScalingLazyListScope.homeSettings(prefs: AppPreferences) {
    item(key = "set-home-header") {
        ListHeader { Text("首页设置", style = MaterialTheme.typography.titleSmall) }
    }
    fun toggle(key: String, label: String, checked: () -> Boolean, save: (Boolean) -> Unit) {
        item(key = key) {
            val context = LocalContext.current
            SwitchButton(
                checked = checked(),
                onCheckedChange = { value ->
                    AppHaptics.toggle(context, value, prefs.hapticIntensity, prefs.hapticEnabled)
                    save(value)
                },
                label = { Text(label) }
            )
        }
    }
    toggle("set-home-greeting", "首页问候", { prefs.homeGreeting }, prefs::persistHomeGreeting)
    toggle("set-home-motion", "动态线条动画", { prefs.homeMotion }, prefs::persistHomeMotion)
    toggle("set-home-names", "个性化称呼", { prefs.homeNames }, prefs::persistHomeNames)
    toggle("set-home-emoji", "Emoji", { prefs.homeEmoji }, prefs::persistHomeEmoji)
}
