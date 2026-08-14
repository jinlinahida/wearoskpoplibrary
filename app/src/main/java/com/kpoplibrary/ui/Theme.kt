package com.kpoplibrary.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

enum class ThemeColor(
    val label: String,
    val primary: Color,
    val primaryDim: Color,
    val primaryContainer: Color,
    val onPrimary: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val secondaryDim: Color,
    val secondaryContainer: Color,
    val onSecondary: Color,
    val onSecondaryContainer: Color
) {
    PURPLE(
        label = "紫色",
        primary = Color(0xFFD0BCFF),
        primaryDim = Color(0xFFB69DF8),
        primaryContainer = Color(0xFF4F378B),
        onPrimary = Color(0xFF381E72),
        onPrimaryContainer = Color(0xFFEADDFF),
        secondary = Color(0xFFCCC2DC),
        secondaryDim = Color(0xFFB0A6C0),
        secondaryContainer = Color(0xFF4A4458),
        onSecondary = Color(0xFF332D41),
        onSecondaryContainer = Color(0xFFE8DEF8)
    ),
    BLUE(
        label = "蓝色",
        primary = Color(0xFFAEC6FF),
        primaryDim = Color(0xFF8CAEFA),
        primaryContainer = Color(0xFF2B4480),
        onPrimary = Color(0xFF002E69),
        onPrimaryContainer = Color(0xFFD8E2FF),
        secondary = Color(0xFFC2C7DE),
        secondaryDim = Color(0xFFA6ABC2),
        secondaryContainer = Color(0xFF414659),
        onSecondary = Color(0xFF2B3042),
        onSecondaryContainer = Color(0xFFDEE1F9)
    ),
    PINK(
        label = "粉色",
        primary = Color(0xFFFFB0C8),
        primaryDim = Color(0xFFF095B0),
        primaryContainer = Color(0xFF6B2943),
        onPrimary = Color(0xFF54112D),
        onPrimaryContainer = Color(0xFFFFD9E2),
        secondary = Color(0xFFE2BDC6),
        secondaryDim = Color(0xFFC5A2AC),
        secondaryContainer = Color(0xFF5A3D46),
        onSecondary = Color(0xFF422730),
        onSecondaryContainer = Color(0xFFFFD9E2)
    ),
    GREEN(
        label = "绿色",
        primary = Color(0xFFA3D5B0),
        primaryDim = Color(0xFF86BA94),
        primaryContainer = Color(0xFF224E34),
        onPrimary = Color(0xFF0B371F),
        onPrimaryContainer = Color(0xFFBEF2CB),
        secondary = Color(0xFFBCCBBF),
        secondaryDim = Color(0xFFA1B0A4),
        secondaryContainer = Color(0xFF3F4A42),
        onSecondary = Color(0xFF28342C),
        onSecondaryContainer = Color(0xFFD8E7DB)
    );

    companion object {
        fun fromStored(value: String?): ThemeColor =
            entries.firstOrNull { it.name == value } ?: PURPLE
    }
}

fun getStoredThemeColor(context: Context): ThemeColor {
    val store = context.getSharedPreferences("theme_preferences", Context.MODE_PRIVATE)
    return ThemeColor.fromStored(store.getString("theme_color", ThemeColor.PURPLE.name))
}

fun saveStoredThemeColor(context: Context, theme: ThemeColor) {
    val store = context.getSharedPreferences("theme_preferences", Context.MODE_PRIVATE)
    store.edit().putString("theme_color", theme.name).apply()
}

@Composable
fun KPopTheme(theme: ThemeColor, content: @Composable () -> Unit) {
    val colorScheme = remember(theme) {
        ColorScheme(
            primary = theme.primary,
            primaryDim = theme.primaryDim,
            primaryContainer = theme.primaryContainer,
            onPrimary = theme.onPrimary,
            onPrimaryContainer = theme.onPrimaryContainer,
            secondary = theme.secondary,
            secondaryDim = theme.secondaryDim,
            secondaryContainer = theme.secondaryContainer,
            onSecondary = theme.onSecondary,
            onSecondaryContainer = theme.onSecondaryContainer
        )
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
