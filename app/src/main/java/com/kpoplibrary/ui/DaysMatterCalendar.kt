package com.kpoplibrary.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

private val localLabel = DateTimeFormatter.ofPattern("M月d日 · EEEE", Locale.SIMPLIFIED_CHINESE)
private val otherYearLabel = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.SIMPLIFIED_CHINESE)

internal data class DaysMatterCalendar(
    val today: LocalDate,
    val selected: LocalDate = today,
    val month: YearMonth = YearMonth.from(today),
    val followsToday: Boolean = true
) {
    val dateLabel: String
        get() = selected.format(if (selected.year == today.year) localLabel else otherYearLabel)

    fun updateToday(date: LocalDate): DaysMatterCalendar = when {
        date == today -> this
        followsToday -> DaysMatterCalendar(date)
        else -> copy(today = date)
    }

    fun select(date: LocalDate): DaysMatterCalendar =
        copy(selected = date, month = YearMonth.from(date), followsToday = date == today)
}

internal class DaysMatterClock(
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = { ZoneId.systemDefault() }
) {
    data class Reading(val date: LocalDate, val millisToNextDay: Long)

    fun read(): Reading {
        val now = clock.instant()
        val timeZone = zone()
        val date = now.atZone(timeZone).toLocalDate()
        val nextDay = date.plusDays(1).atStartOfDay(timeZone).toInstant()
        return Reading(date, Duration.between(now, nextDay).toMillis().coerceAtLeast(1))
    }

    suspend fun observe(context: Context, onDate: (LocalDate) -> Unit) {
        val changes = Channel<Unit>(Channel.CONFLATED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                changes.trySend(Unit)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            while (true) {
                val reading = read()
                onDate(reading.date)
                withTimeoutOrNull(reading.millisToNextDay) { changes.receive() }
            }
        } finally {
            context.unregisterReceiver(receiver)
            changes.close()
        }
    }
}
