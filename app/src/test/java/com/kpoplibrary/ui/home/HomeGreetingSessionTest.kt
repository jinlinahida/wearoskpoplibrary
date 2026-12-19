package com.kpoplibrary.ui.home

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kpoplibrary.data.GreetingNames
import com.kpoplibrary.data.LibraryRoomTestApplication
import com.kpoplibrary.ui.AppPreferences
import com.kpoplibrary.ui.home.greeting.Occasion
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LibraryRoomTestApplication::class, sdk = [34])
class HomeGreetingSessionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val store = app.getSharedPreferences("test_visits", Context.MODE_PRIVATE)
    private var now = LocalDateTime.of(2026, 12, 19, 10, 15)
    private var elapsed = 0L
    private val options = GreetingOptions(names = true, emoji = true, filter = "GIRL")
    private val reads = mutableListOf<String?>()
    private fun session() = HomeGreetingSession(store, { kind ->
        reads += kind
        GreetingNames(listOf("MY"), listOf("Winter"))
    }, Random(32), { now.atZone(ZoneId.systemDefault()).toInstant() }, { elapsed })

    @Test
    fun sameVisitDoesNotRereadOrRestartAndLongAbsenceOrNewDateStartsFresh() = runBlocking {
        val session = session()
        session.enter(options)
        val first = requireNotNull(session.visit)
        assertEquals(Occasion.FIRST, first.words?.visit)
        first.animation.advance(33)
        session.pause()
        elapsed += 899_999
        now = now.plusMinutes(15)
        repeat(5) { session.enter(options) }
        assertSame(first, session.visit)
        assertEquals(33L, session.visit!!.animation.millis)
        assertEquals(listOf("GIRL"), reads)
        session.pause()
        elapsed += 900_000
        now = now.plusMinutes(15)
        session.enter(options)
        val later = requireNotNull(session.visit)
        assertNotSame(first, later)
        assertEquals(Occasion.AGAIN, later.words?.visit)
        assertNotEquals(first.animation.program.firstForm, later.animation.program.firstForm)
        now = now.plusDays(1)
        session.enter(options)
        assertEquals(Occasion.TODAY, session.visit?.words?.visit)
        assertEquals(3, reads.size)
    }

    @Test
    fun coldStartKeepsFourShownIdsAndLastFormButNoFavoriteNames() = runBlocking {
        val first = session()
        first.enter(options)
        val active = requireNotNull(first.visit)
        repeat(6) { first.shown(active, it.toString()) }
        first.shown(active, "5")
        assertFalse(store.all.values.any { "Winter" in it.toString() || "MY" in it.toString() })
        val cold = session()
        now = now.plusDays(4)
        cold.enter(options)
        val next = requireNotNull(cold.visit)
        assertEquals(listOf("5", "4", "3", "2"), next.words?.recent)
        assertEquals(Occasion.AWAY, next.words?.visit)
        assertNotEquals(active.animation.program.firstForm, next.animation.program.firstForm)
    }

    @Test
    fun personalizationChangesAreImmediateAndTurningItOffSkipsTheQuery() = runBlocking {
        val session = session()
        session.enter(options)
        val original = requireNotNull(session.visit)
        assertEquals(listOf("MY"), original.words?.names?.fandoms)
        session.enter(options.copy(emoji = false))
        assertSame(original.words?.names, session.visit?.words?.names)
        assertEquals(false, session.visit?.words?.emoji)
        assertEquals(1, reads.size)
        session.enter(options.copy(names = false, emoji = false, filter = null))
        assertSame(original.animation, session.visit!!.animation)
        assertNotEquals(original.textSeed, session.visit!!.textSeed)
        assertEquals(GreetingNames(), session.visit?.words?.names)
        assertEquals(false, session.visit?.words?.emoji)
        assertEquals(1, reads.size)
        session.enter(options.copy(filter = "BOY"))
        assertEquals(listOf("GIRL", "BOY"), reads)
        session.enter(null)
        assertNull(session.visit)
        assertEquals(2, reads.size)
    }

    @Test
    fun failedQueryFallsBackButCancellationCanRetryTheSameVisit() = runBlocking {
        val failed = HomeGreetingSession(store, { error("not available") })
        failed.enter(options)
        assertEquals(GreetingNames(), failed.visit?.words?.names)
        var cancelled = true
        val retry = HomeGreetingSession(store, {
            if (cancelled) throw CancellationException()
            GreetingNames(listOf("ONCE"))
        })
        try {
            retry.enter(options)
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            cancelled = false
        }
        val visit = requireNotNull(retry.visit)
        assertNull(visit.words)
        retry.enter(options)
        assertSame(visit, retry.visit)
        assertEquals(listOf("ONCE"), visit.words?.names?.fandoms)
    }

    @Test
    fun homeSwitchesDefaultOnAndPersistIndependentlyOfGlobalAnimation() {
        val prefs = AppPreferences(app)
        assertTrue(prefs.homeGreeting && prefs.homeMotion && prefs.homeNames && prefs.homeEmoji)
        prefs.persistHomeMotion(false)
        prefs.persistHomeEmoji(false)
        val second = AppPreferences(app)
        assertTrue(second.homeGreeting && second.homeNames && second.animations)
        assertFalse(second.homeMotion || second.homeEmoji)
        second.persistHomeNames(false)
        second.persistHomeGreeting(false)
        val third = AppPreferences(app)
        assertFalse(third.homeGreeting || third.homeMotion || third.homeNames || third.homeEmoji)
    }
}
