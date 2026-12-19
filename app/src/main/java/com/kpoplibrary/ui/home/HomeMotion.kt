package com.kpoplibrary.ui.home

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.wear.compose.foundation.LocalReduceMotion
import com.kpoplibrary.ui.home.animation.LinePlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun screenInteractive(): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (state != Lifecycle.State.RESUMED || !LocalWindowInfo.current.isWindowFocused) return false

    // An activity may remain resumed on the always-on display. DOZE and DOZE_SUSPEND
    // must both stop the clock, even if the destination is retained by the pager.
    val view = LocalView.current
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    fun isOn() = view.display?.state == Display.STATE_ON && power.isInteractive
    var interactive by remember(view) { mutableStateOf(isOn()) }
    DisposableEffect(view, context) {
        val displays = context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(displayId: Int) { interactive = isOn() }
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) { interactive = isOn() }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                interactive = intent.action == Intent.ACTION_SCREEN_ON && isOn()
            }
        }
        val actions = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        displays.registerDisplayListener(listener, null)
        ContextCompat.registerReceiver(context, receiver, actions, ContextCompat.RECEIVER_NOT_EXPORTED)
        interactive = isOn()
        onDispose {
            displays.unregisterDisplayListener(listener)
            context.unregisterReceiver(receiver)
        }
    }
    return interactive
}

@Composable
internal fun systemMotionAllowed(): Boolean {
    if (LocalReduceMotion.current) return false
    val resolver = LocalContext.current.contentResolver
    val key = Settings.Global.ANIMATOR_DURATION_SCALE
    fun enabled() = ValueAnimator.areAnimatorsEnabled() && Settings.Global.getFloat(resolver, key, 1f) > 0f
    var allowed by remember(resolver) { mutableStateOf(enabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { allowed = enabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return allowed
}

@Composable
internal fun PlayWhileVisible(player: LinePlayer, playing: Boolean) {
    LaunchedEffect(player, playing) {
        if (!playing) return@LaunchedEffect
        // Wait for the display vsync after the delay (roughly 30 fps on 60/90 Hz).
        // Reset only the time origin on resume, never replay the entrance or catch up.
        var last = withInfiniteAnimationFrameNanos { it }
        while (isActive) {
            delay(25L)
            val now = withInfiniteAnimationFrameNanos { it }
            player.advance((now - last) / 1_000_000L)
            last = now
        }
    }
}
