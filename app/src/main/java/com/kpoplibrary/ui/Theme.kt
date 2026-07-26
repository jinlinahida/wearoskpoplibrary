package com.kpoplibrary.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.flow.Flow

enum class ThemeColor(val label: String, val accent: Color) {
    PURPLE("紫色", Color(0xFF6750A4)),
    BLUE("蓝色", Color(0xFF3F63B5)),
    PINK("粉色", Color(0xFFB84F78)),
    GREEN("绿色", Color(0xFF397A5A));

    companion object {
        fun fromStored(value: String?): ThemeColor =
            entries.firstOrNull { it.name == value } ?: PURPLE
    }
}

private val Context.themeDataStore by preferencesDataStore(name = "theme_preferences")
private val THEME_COLOR_KEY = stringPreferencesKey("theme_color")

val Context.themePreferences: Flow<Preferences>
    get() = themeDataStore.data

suspend fun Context.saveThemeColor(theme: ThemeColor) {
    themeDataStore.edit { preferences ->
        preferences[THEME_COLOR_KEY] = theme.name
    }
}

fun Preferences.storedThemeColor(): ThemeColor =
    ThemeColor.fromStored(this[THEME_COLOR_KEY])

@Composable
fun KPopTheme(theme: ThemeColor, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val themed = remember(base, theme) {
        base.copy(
            primary = theme.accent,
            primaryDim = theme.accent,
            primaryContainer = theme.accent,
            onPrimary = Color.White,
            onPrimaryContainer = Color.White,
            secondary = theme.accent,
            secondaryDim = theme.accent,
            secondaryContainer = theme.accent,
            onSecondary = Color.White,
            onSecondaryContainer = Color.White
        )
    }
    MaterialTheme(colorScheme = themed, content = content)
}
