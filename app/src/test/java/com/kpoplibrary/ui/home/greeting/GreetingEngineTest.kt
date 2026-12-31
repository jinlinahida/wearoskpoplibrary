package com.kpoplibrary.ui.home.greeting

import com.kpoplibrary.data.GreetingNames
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GreetingEngineTest {
    private val now = LocalDateTime.of(2026, 12, 16, 20, 30)
    private val names = GreetingNames(listOf("S2U", "哈啾", "MY"), listOf("Winter", "志宇"))
    private val context = GreetingContext(now, now.toLocalDate(), names)
    private val templates = greetingCatalog.associateBy { it.id }

    private fun pick(request: GreetingContext, random: Random) =
        requireNotNull(GreetingEngine.choose(request, random) { it })

    @Test
    fun timeRangesIncludeStartAndExcludeNextStart() {
        val starts = listOf("00:00", "05:00", "08:00", "11:30", "14:00", "17:00", "19:00", "22:00")
        for ((index, text) in starts.withIndex()) {
            val start = LocalTime.parse(text)
            assertEquals(DayPart.entries[index], dayPart(start))
            assertEquals(DayPart.entries[(index + 7) % 8], dayPart(start.minusNanos(1)))
        }
    }

    @Test
    fun visitsWeekdaysAndAnnualEventsUseLocalCalendarDates() {
        fun request(date: String, previous: LocalDate? = null) =
            GreetingContext(LocalDate.parse(date).atTime(0, 1), previous)
        assertEquals(Occasion.FIRST, request("2026-12-16").visit)
        assertEquals(Occasion.AGAIN, context.visit)
        assertEquals(Occasion.TODAY, context.copy(previous = now.toLocalDate().minusDays(1)).visit)
        assertEquals(Occasion.AWAY, context.copy(previous = now.toLocalDate().minusDays(3)).visit)
        assertEquals("周三", context.weekday)
        assertTrue(Occasion.MONDAY in request("2026-12-14").occasions)
        assertTrue(Occasion.FRIDAY in request("2026-12-18").occasions)
        assertTrue(Occasion.SATURDAY in request("2026-12-19").occasions)
        val sunday = request("2026-12-20")
        assertEquals("周日", sunday.weekday)
        assertTrue(sunday.occasions.containsAll(listOf(Occasion.SUNDAY, Occasion.WEEKEND)))
        assertFalse(Occasion.WEEKEND in context.occasions)
        assertEquals(Occasion.CHRISTMAS_EVE, request("2026-12-24").holiday)
        assertEquals(Occasion.CHRISTMAS, request("2026-12-25").holiday)
        assertEquals(Occasion.YEAR_END, request("2026-12-31").holiday)
        assertEquals(Occasion.NEW_YEAR, request("2027-01-01").holiday)
    }

    @Test
    fun catalogHasDistinctCompleteEligibleTemplatesAndNoMixedNames() {
        assertEquals(greetingCatalog.size, templates.size)
        val unique = greetingCatalog.map {
            (it.main + it.supporting.orEmpty()).replace(Regex("\\{[^}]*}"), "").filter(Char::isLetterOrDigit)
        }.toSet()
        assertTrue(unique.size >= 100)
        assertEquals(greetingCatalog.size, unique.size)
        val reached = mutableSetOf<String>()
        for (day in 0..19) for (hour in listOf(2, 6, 10, 12, 15, 18, 20, 23)) {
            val time = now.plusDays(day.toLong()).withHour(hour)
            for (prior in listOf(null, 0L, 1L, 5L)) {
                val request = context.copy(now = time, previous = prior?.let { time.toLocalDate().minusDays(it) })
                for (template in GreetingEngine.eligible(request)) {
                    assertTrue(template.part == null || template.part == request.part)
                    assertTrue(template.occasion == null || template.occasion in request.occasions)
                    val sentence = template.main + template.supporting.orEmpty()
                    assertEquals(template.category == Category.FANDOM, "{fandom}" in sentence)
                    assertEquals(template.category == Category.ARTIST, "{artist}" in sentence)
                    reached += template.id
                }
            }
        }
        assertEquals(templates.keys, reached)
    }

    @Test
    fun weightedChoiceKeepsBothFandomAliasesAndArtistsSeparateWithOccasionalEmoji() {
        val random = Random(547)
        val seen = mutableSetOf<String>()
        val counts = mutableMapOf<Category, Int>()
        var emoji = 0
        repeat(5000) {
            val text = pick(context, random)
            val template = templates.getValue(text.id)
            counts[template.category] = (counts[template.category] ?: 0) + 1
            val sentence = text.main + text.supporting.orEmpty()
            assertFalse('{' in sentence || '}' in sentence || "null" in sentence)
            val mentioned = (names.fandoms + names.artists).filter { it in sentence }
            seen += mentioned
            when (template.category) {
                Category.FANDOM -> assertTrue(mentioned.single() in names.fandoms)
                Category.ARTIST -> assertTrue(mentioned.single() in names.artists)
                else -> assertTrue(mentioned.isEmpty())
            }
            if (template.emoji != null && text.main.endsWith(template.emoji)) emoji++
        }
        assertEquals((names.fandoms + names.artists).toSet(), seen)
        assertTrue("emoji=$emoji", emoji in 750..1250)
        for (category in Category.entries) {
            assertEquals(category.weight.toDouble(), counts.getValue(category) / 50.0, 2.5)
        }
    }

    @Test
    fun noNamesOrEmojiSkipsOnlyUnavailableTemplates() {
        val off = context.copy(names = GreetingNames(), emoji = false)
        val eligible = GreetingEngine.eligible(off)
        assertFalse(eligible.any { it.category == Category.FANDOM || it.category == Category.ARTIST })
        assertTrue(eligible.any { it.category == Category.TIME })
        val random = Random(82)
        repeat(200) {
            val text = pick(off, random)
            val template = templates.getValue(text.id)
            assertEquals(template.main.replace("{weekday}", "周三"), text.main)
            assertEquals(template.supporting, text.supporting)
        }
        val solo = context.copy(names = GreetingNames(artists = listOf("Sana")))
        assertFalse(GreetingEngine.eligible(solo).any { it.category == Category.FANDOM })
        assertTrue(GreetingEngine.eligible(solo).any { it.category == Category.ARTIST })
    }

    @Test
    fun recentFourAreAvoidedEvenWhenNamesOrEmojiChange() {
        var request = context
        val random = Random(45)
        repeat(250) {
            val selected = pick(request, random)
            assertFalse(selected.id in request.recent)
            request = request.copy(
                emoji = !request.emoji,
                recent = (listOf(selected.id) + request.recent).take(GreetingEngine.HISTORY_SIZE)
            )
        }
        val onlyFit = request.recent.first()
        val fallback = GreetingEngine.choose(request, random) { it.takeIf { it.id == onlyFit } }
        assertEquals(onlyFit, fallback?.id)
    }

    @Test
    fun rejectingOversizedSentencesNeverTruncatesNamesOrReplacesPartsIndependently() {
        val long = "LONG_FANDOM_NAME_THAT_WILL_NOT_FIT"
        val request = context.copy(names = GreetingNames(listOf(long), listOf(long)))
        val random = Random(122)
        repeat(100) {
            val result = GreetingEngine.choose(request, random) {
                it.takeIf { value -> value.main.length <= 6 && value.supporting.orEmpty().length <= 8 }
            }
            assertNotNull(result)
            val category = templates.getValue(result!!.id).category
            assertTrue(category != Category.ARTIST && category != Category.FANDOM)
        }
        assertEquals(pick(request, Random(145)), pick(request, Random(145)))
    }
}
