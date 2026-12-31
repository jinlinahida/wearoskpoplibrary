package com.kpoplibrary.data

import com.kpoplibrary.ui.DaysMatterUiState
import com.kpoplibrary.ui.FavoriteAlertInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class DaysMatterTest {

    @Test
    fun calculateAgeCorrectlyCalculatesYears() {
        val today = LocalDate.of(2026, 10, 2)
        // Same day: exact 20 years
        assertEquals(20, calculateAge("2006-10-02", today))
        // Birthday tomorrow: 19 years
        assertEquals(19, calculateAge("2006-10-03", today))
        // Birthday yesterday: 20 years
        assertEquals(20, calculateAge("2006-10-01", today))
        // Born this year: 0
        assertEquals(0, calculateAge("2026-05-01", today))
        // Invalid date returns 0 safely
        assertEquals(0, calculateAge("invalid-date", today))
    }

    @Test
    fun calculateDebutYearsCorrectlyCalculatesAnniversary() {
        val today = LocalDate.of(2026, 10, 2)
        assertEquals(1, calculateDebutYears("2025-02-24", today))
        assertEquals(5, calculateDebutYears("2021-11-17", today))
        assertEquals(0, calculateDebutYears("2026-01-01", today))
        // Invalid date returns 0 safely
        assertEquals(0, calculateDebutYears("", today))
    }

    @Test
    fun getMonthDaysForDateHandlesNormalAndLeapYearEdgeCases() {
        // Normal day
        val normalDay = LocalDate.of(2026, 10, 2)
        assertEquals(listOf("10-02"), getMonthDaysForDate(normalDay))

        // Feb 28 on a leap year (2024 is leap): only returns 02-28 because 02-29 exists on the calendar
        val leapYearFeb28 = LocalDate.of(2024, 2, 28)
        assertEquals(listOf("02-28"), getMonthDaysForDate(leapYearFeb28))

        // Feb 28 on a non-leap year (2026 is non-leap): includes both 02-28 and 02-29
        val nonLeapYearFeb28 = LocalDate.of(2026, 2, 28)
        assertEquals(listOf("02-28", "02-29"), getMonthDaysForDate(nonLeapYearFeb28))
    }

    @Test
    fun calendarQueriesAlwaysUseTheAsciiDigitsStoredInTheDatabase() {
        val category = Locale.Category.FORMAT
        val previous = Locale.getDefault(category)
        try {
            Locale.setDefault(category, Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals(listOf("08-31"), getMonthDaysForDate(LocalDate.of(2026, 8, 31)))
        } finally {
            Locale.setDefault(category, previous)
        }
    }

    @Test
    fun daysMatterUiStateProperties() {
        val emptyState = DaysMatterUiState(isLoaded = true)
        assertTrue(emptyState.isEmpty)
        assertFalse(emptyState.hasFavoriteEvents)

        val birthdayItem = BirthdayUiModel(
            id = 1L,
            name = "Kyungmin",
            koreanName = "경민",
            birthday = "2006-10-02",
            groupId = 10L,
            groupName = "TWS",
            age = 20,
            isFavorite = true
        )

        val stateWithFav = DaysMatterUiState(
            date = LocalDate.of(2026, 10, 2),
            birthdays = listOf(birthdayItem),
            isLoaded = true,
            isToday = false
        )
        assertFalse(stateWithFav.isEmpty)
        assertTrue(stateWithFav.hasFavoriteEvents)
        assertFalse(stateWithFav.isToday)
        assertEquals(1, stateWithFav.favoriteBirthdays.size)
        assertEquals("Kyungmin", stateWithFav.favoriteBirthdays[0].name)
    }

    @Test
    fun sundayFirstDayOfWeekOffsetCalculatesCorrectly() {
        // 2026-10-01 is Thursday (value 4). 4 % 7 = 4.
        val oct2026 = LocalDate.of(2026, 10, 1)
        assertEquals(4, oct2026.dayOfWeek.value % 7)

        // 2026-11-01 is Sunday (value 7). 7 % 7 = 0.
        val nov2026 = LocalDate.of(2026, 11, 1)
        assertEquals(0, nov2026.dayOfWeek.value % 7)

        // 2026-12-01 is Tuesday (value 2). 2 % 7 = 2.
        val dec2026 = LocalDate.of(2026, 12, 1)
        assertEquals(2, dec2026.dayOfWeek.value % 7)
    }

    @Test
    fun favoriteAlertInfoTotalCount() {
        val birthdayItem = BirthdayUiModel(
            id = 1L,
            name = "Kyungmin",
            koreanName = "경민",
            birthday = "2006-10-02",
            groupId = null,
            groupName = null,
            age = 20,
            isFavorite = true
        )
        val debutItem = DebutUiModel(
            id = 2L,
            name = "aespa",
            koreanName = "에스파",
            type = GroupType.GIRL,
            debutDate = "2020-11-17",
            anniversaryYears = 6,
            isFavorite = true
        )
        val alert = FavoriteAlertInfo(
            favoriteBirthdays = listOf(birthdayItem),
            favoriteDebuts = listOf(debutItem)
        )
        assertEquals(2, alert.totalCount)
    }
}
