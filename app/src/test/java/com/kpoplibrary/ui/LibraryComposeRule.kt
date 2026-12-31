package com.kpoplibrary.ui

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

/** Release 清单不包含 Compose 测试宿主，只在 Robolectric 的包管理器中补齐。 */
internal fun createLibraryComposeRule() = run {
    val app = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    createAndroidComposeRule<ComponentActivity>()
}
