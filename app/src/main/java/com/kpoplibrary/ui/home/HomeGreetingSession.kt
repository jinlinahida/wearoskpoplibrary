package com.kpoplibrary.ui.home

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kpoplibrary.data.GreetingNames
import com.kpoplibrary.ui.AppPreferences
import com.kpoplibrary.ui.LibraryViewModel
import com.kpoplibrary.ui.home.animation.LinePlayer
import com.kpoplibrary.ui.home.animation.LineProgram
import com.kpoplibrary.ui.home.greeting.GreetingContext
import com.kpoplibrary.ui.home.greeting.GreetingEngine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class GreetingOptions(val names: Boolean, val emoji: Boolean, val filter: String?)

internal class HomeVisit(
    val animation: LinePlayer,
    val textSeed: Int,
    val now: LocalDateTime,
    val previous: LocalDate?,
    val options: GreetingOptions
) {
    var words by mutableStateOf<GreetingContext?>(null)
    var shownId: String? = null
}

/** Activity-scoped. Navigating away from the home destination is not leaving the app. */
internal class HomeGreetingSession(
    private val store: SharedPreferences,
    private val loadNames: suspend (String?) -> GreetingNames,
    private val random: Random = Random.Default,
    private val wallClock: () -> Instant = Instant::now,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime
) {
    var visit by mutableStateOf<HomeVisit?>(null)
        private set
    private var pausedAt: Long? = null

    fun pause() {
        pausedAt = elapsed()
    }

    suspend fun enter(options: GreetingOptions?) {
        val away = pausedAt?.let { elapsed() - it } ?: 0L
        pausedAt = null
        if (options == null) {
            visit = null
            return
        }

        val instant = wallClock()
        val zone = ZoneId.systemDefault()
        val now = instant.atZone(zone).toLocalDateTime()
        val old = visit
        val next = when {
            old == null || old.now.toLocalDate() != now.toLocalDate() || away >= RETURN_MS -> {
                val previous = store.getLong(LAST_VISIT, 0).takeIf { it > 0 }
                    ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                val program = LineProgram.create(random, store.getString(LAST_FORM, null))
                store.edit().putLong(LAST_VISIT, instant.toEpochMilli())
                    .putString(LAST_FORM, program.firstForm.name).apply()
                HomeVisit(LinePlayer(program), random.nextInt(), now, previous, options)
            }
            old.options != options -> HomeVisit(old.animation, random.nextInt(), now, old.previous, options)
            old.words == null -> old // the activity paused while reading the initial snapshot
            else -> return
        }
        visit = next
        val reusable = old?.takeIf {
            it.animation === next.animation && it.options.names && it.options.filter == options.filter
        }?.words?.names
        val names = if (options.names) reusable ?: snapshot(options.filter) else GreetingNames()
        if (visit === next) {
            next.words = GreetingContext(next.now, next.previous, names, history(), options.emoji)
        }
    }

    private suspend fun snapshot(kind: String?): GreetingNames = try {
        withTimeoutOrNull(750L) { withContext(Dispatchers.IO) { loadNames(kind) } } ?: GreetingNames()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        GreetingNames()
    }

    fun shown(current: HomeVisit, id: String) {
        if (current !== visit || current.shownId == id) return
        current.shownId = id
        val ids = (listOf(id) + history()).distinct().take(GreetingEngine.HISTORY_SIZE)
        store.edit().putString(HISTORY, ids.joinToString(",")).apply()
    }

    private fun history() = store.getString(HISTORY, null).orEmpty().split(',')
        .filter { it.isNotBlank() }.take(GreetingEngine.HISTORY_SIZE)

    private companion object {
        const val LAST_VISIT = "home_last_visit"
        const val LAST_FORM = "home_last_form"
        const val HISTORY = "home_greeting_history"
        const val RETURN_MS = 15 * 60 * 1000L
    }
}

@Composable
internal fun ObserveHomeVisits(vm: LibraryViewModel, prefs: AppPreferences, today: LocalDate) {
    // Use the Activity lifecycle above the NavHost. The hero uses the narrower destination lifecycle.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val filter by vm.contentGroupType.collectAsStateWithLifecycle()
    val session = vm.homeGreeting
    val options = if (prefs.homeGreeting) {
        GreetingOptions(prefs.homeNames, prefs.homeEmoji, filter.takeIf { prefs.homeNames })
    } else null
    DisposableEffect(lifecycle, session) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) session.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(session, lifecycle, today, options) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { session.enter(options) }
    }
}
