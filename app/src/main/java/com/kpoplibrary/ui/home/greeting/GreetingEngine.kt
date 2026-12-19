package com.kpoplibrary.ui.home.greeting

import com.kpoplibrary.data.GreetingNames
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.random.Random

internal enum class DayPart { LATE, DAWN, MORNING, NOON, AFTERNOON, DUSK, EVENING, NIGHT }

internal fun dayPart(time: LocalTime): DayPart = when (time.hour * 60 + time.minute) {
    in 0 until 300 -> DayPart.LATE
    in 300 until 480 -> DayPart.DAWN
    in 480 until 690 -> DayPart.MORNING
    in 690 until 840 -> DayPart.NOON
    in 840 until 1020 -> DayPart.AFTERNOON
    in 1020 until 1140 -> DayPart.DUSK
    in 1140 until 1320 -> DayPart.EVENING
    else -> DayPart.NIGHT
}

internal enum class Occasion {
    FIRST, TODAY, AGAIN, AWAY, MONDAY, FRIDAY, SATURDAY, SUNDAY, WEEKEND,
    NEW_YEAR, CHRISTMAS_EVE, CHRISTMAS, YEAR_END
}

internal data class GreetingContext(
    val now: LocalDateTime,
    val previous: LocalDate?,
    val names: GreetingNames = GreetingNames(),
    val recent: List<String> = emptyList(),
    val emoji: Boolean = true
) {
    val part = dayPart(now.toLocalTime())
    val weekday = "周" + "一二三四五六日"[now.dayOfWeek.value - 1]
    val holiday = when (now.monthValue * 100 + now.dayOfMonth) {
        101 -> Occasion.NEW_YEAR
        1224 -> Occasion.CHRISTMAS_EVE
        1225 -> Occasion.CHRISTMAS
        1231 -> Occasion.YEAR_END
        else -> null
    }
    val visit = when {
        previous == null -> Occasion.FIRST
        previous == now.toLocalDate() -> Occasion.AGAIN
        ChronoUnit.DAYS.between(previous, now.toLocalDate()) >= 3 -> Occasion.AWAY
        else -> Occasion.TODAY
    }
    val occasions = buildSet {
        add(visit)
        holiday?.let(::add)
        when (now.dayOfWeek) {
            DayOfWeek.MONDAY -> add(Occasion.MONDAY)
            DayOfWeek.FRIDAY -> add(Occasion.FRIDAY)
            DayOfWeek.SATURDAY -> add(Occasion.SATURDAY)
            DayOfWeek.SUNDAY -> add(Occasion.SUNDAY)
            else -> Unit
        }
        if (now.dayOfWeek.value >= 6) add(Occasion.WEEKEND)
    }
}

internal data class Greeting(val id: String, val main: String, val supporting: String? = null) {
    companion object {
        val Short = Greeting("short", "嗨")
    }
}

internal object GreetingEngine {
    const val HISTORY_SIZE = 4

    fun eligible(context: GreetingContext) = greetingCatalog.filter { template ->
        (template.part == null || template.part == context.part) &&
            (template.occasion == null || template.occasion in context.occasions) &&
            (template.category != Category.FANDOM || context.names.fandoms.isNotEmpty()) &&
            (template.category != Category.ARTIST || context.names.artists.isNotEmpty())
    }

    /** The caller can reject an entire sentence that doesn't fit. No substring of a name is used. */
    fun <T : Any> choose(context: GreetingContext, random: Random, fit: (Greeting) -> T?): T? {
        val candidates = eligible(context)
        val useEmoji = context.emoji && random.nextInt(100) < 23
        val (old, fresh) = candidates.partition { it.id in context.recent }
        for (pool in listOf(fresh, old)) {
            val groups = pool.groupBy { it.category }.toMutableMap()
            while (groups.isNotEmpty()) {
                // Draw a category before drawing a template so a larger catalog doesn't
                // accidentally give one subject more weight.
                val category = groups.keys.weighted(random) {
                    if (it != Category.OCCASION) it.weight else context.occasionWeight()
                }
                val templates = groups.remove(category)!!
                val preferred = if (category == Category.OCCASION) {
                    context.holiday ?: context.visit.takeIf { it == Occasion.FIRST || it == Occasion.AWAY }
                } else null
                val formats = templates.groupBy { it.format }
                val format = formats.keys.weighted(random) { it.weight }
                val ordered = templates.shuffled(random).sortedBy {
                    when {
                        preferred != null && it.occasion == preferred -> 0
                        it.format == format -> 1
                        else -> 2
                    }
                }
                val names = when (category) {
                    Category.FANDOM -> nameChoices(context.names.fandoms, context.names.biasFandoms, random)
                    Category.ARTIST -> nameChoices(context.names.artists, context.names.biasArtists, random)
                    else -> listOf("")
                }
                for (name in names) for (template in ordered) {
                    val phrase = template.render(name, context.weekday)
                    if (useEmoji && template.emoji != null) {
                        fit(phrase.copy(main = "${phrase.main} ${template.emoji}"))?.let { return it }
                    }
                    fit(phrase)?.let { return it }
                }
            }
        }
        return null
    }

    private fun GreetingContext.occasionWeight() = when {
        holiday != null -> 65
        visit == Occasion.FIRST -> 45
        visit == Occasion.AWAY -> 25
        Occasion.WEEKEND in occasions -> 13
        else -> Category.OCCASION.weight
    }

    private fun nameChoices(names: List<String>, biases: List<String>, random: Random): List<String> {
        // A bias gets an extra chance, but regular favorites are still eligible.
        val pool = if (biases.isNotEmpty() && random.nextBoolean()) biases else names
        val first = pool.random(random)
        val short = names.minBy { it.length }
        return if (short == first) listOf(first) else listOf(first, short)
    }

    private fun GreetingTemplate.render(name: String, weekday: String): Greeting {
        fun fill(line: String): String {
            val artist = if (name.firstOrNull()?.isLetter() == true && name.first().code < 128) " $name " else name
            return line.replace("{weekday}", weekday).replace("{fandom}", name)
                .replace("{artist}", artist).trim().replace(" ？", "？")
        }
        return Greeting(id, fill(main), supporting?.let(::fill))
    }

    private inline fun <T> Collection<T>.weighted(random: Random, weight: (T) -> Int): T {
        var draw = random.nextInt(sumOf(weight))
        for (choice in this) {
            draw -= weight(choice)
            if (draw < 0) return choice
        }
        error("No eligible greeting")
    }
}
