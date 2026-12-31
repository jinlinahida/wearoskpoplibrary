package com.kpoplibrary.ui

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DaysMatterCalendarTest {
    @Test
    fun followingTodayMovesBothSelectionAndMonthAfterYearBoundary() {
        val december = LocalDate.of(2026, 12, 31)
        val january = december.plusDays(1)
        val result = DaysMatterCalendar(december).updateToday(january)
        assertEquals(january, result.selected)
        assertEquals(YearMonth.of(2027, 1), result.month)
        assertTrue(result.followsToday)
    }

    @Test
    fun explicitSelectionRemainsManualWhenItBecomesToday() {
        val december = LocalDate.of(2026, 12, 31)
        val january = december.plusDays(1)
        val viewed = YearMonth.of(2027, 2)
        val result = DaysMatterCalendar(december).select(january)
            .copy(month = viewed).updateToday(january).updateToday(january.plusDays(5))
        assertEquals(january, result.selected)
        assertEquals(viewed, result.month)
        assertFalse(result.followsToday)
        assertTrue(result.select(result.today).followsToday)
    }

    @Test
    fun timeZoneChangeRefreshesDateWithoutChangingInstant() {
        val instant = Instant.parse("2026-12-31T16:00:00Z")
        var zone: ZoneId = ZoneOffset.UTC
        val clock = DaysMatterClock(Clock.fixed(instant, ZoneOffset.UTC)) { zone }
        assertEquals(LocalDate.of(2026, 12, 31), clock.read().date)
        zone = ZoneId.of("Asia/Shanghai")
        assertEquals(LocalDate.of(2027, 1, 1), clock.read().date)
    }

    @Test
    fun midnightUsesLocalDayEvenWhenDaylightSavingShortensIt() {
        val instant = Instant.parse("2026-03-08T05:00:00Z")
        val clock = DaysMatterClock(Clock.fixed(instant, ZoneOffset.UTC)) {
            ZoneId.of("America/New_York")
        }
        assertEquals(23 * 3_600_000L, clock.read().millisToNextDay)
    }
}
