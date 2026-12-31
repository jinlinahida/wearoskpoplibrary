package com.kpoplibrary.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import java.time.LocalDate
import java.time.YearMonth

/** 日期与提示分别占一行。空间不足时先让出图标位置，关掉动画后也能读到完整日期。 */
@Composable
internal fun DaysDateCard(calendar: DaysMatterCalendar, onClick: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showIcon = maxWidth >= 24.dp + with(LocalDensity.current) { 122.sp.toDp() }
        KPopCardButton(
            modifier = Modifier.fillMaxWidth(), onClick = onClick,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            CompactCardLabels(
                title = calendar.dateLabel,
                subtitle = if (calendar.selected == calendar.today) "今天 · 点击展开月历" else "点击展开月历",
                heading = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
                align = if (showIcon) TextAlign.Start else TextAlign.Center,
            )
            if (showIcon) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    painterResource(R.drawable.ic_calendar), contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
internal fun DaysCalendarScreen(vm: LibraryViewModel, back: () -> Unit) {
    val calendar by vm.daysMatterCalendar.collectAsStateWithLifecycle()
    val events by vm.monthEventDays.collectAsStateWithLifecycle()
    // 月历有自己的年月标题，避免与系统时间和底层列表的滚动指示条重叠。
    ScreenScaffold(timeText = {}, contentPadding = PaddingValues(0.dp)) {
        WearMiniCalendar(
            viewingMonth = calendar.month,
            selectedDate = calendar.selected,
            today = calendar.today,
            eventDays = events?.takeIf { it.first == calendar.month }?.second.orEmpty(),
            onPreviousMonth = vm::previousCalendarMonth,
            onNextMonth = vm::nextCalendarMonth,
            onSelectDate = {
                vm.selectDaysMatterDate(it)
                back()
            },
            onResetToday = {
                vm.resetDaysMatterDateToToday()
                back()
            },
            onDismiss = back,
        )
    }
}

private val weekdays = listOf("日", "一", "二", "三", "四", "五", "六")

/** 月份栏和底栏靠近圆心，星期和日期严格共用七列。四至六周按剩余空间等分，无需滚屏。 */
@Composable
internal fun WearMiniCalendar(
    viewingMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    eventDays: Set<Int>,
    onSelectDate: (LocalDate) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onResetToday: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticEnabled.current
    val intensity = LocalHapticIntensity.current
    // 即使用户在圆表上手动选了方屏，月历也必须避开物理表盘边缘。
    val round = LocalConfiguration.current.isScreenRound || LocalRoundMode.current
    val start = viewingMonth.atDay(1).dayOfWeek.value % 7
    val days = viewingMonth.lengthOfMonth()
    val weeks = (start + days + 6) / 7
    val rotary = if (LocalRotaryEnabled.current) {
        val requester = remember { FocusRequester() }
        var distance by remember { mutableFloatStateOf(0f) }
        val step = with(density) { 20.dp.toPx() }
        LaunchedEffect(requester) { requester.requestFocus() }
        Modifier.onRotaryScrollEvent { event ->
            distance += event.verticalScrollPixels
            if (distance >= step || distance <= -step) {
                if (distance > 0) onNextMonth() else onPreviousMonth()
                distance = 0f
                AppHaptics.tick(context, intensity, haptic)
            }
            true
        }.focusRequester(requester).focusable()
    } else Modifier

    TopSpotlightBackground(LocalThemeColor.current, modifier.fillMaxSize().then(rotary)) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val diameter = minOf(maxWidth, maxHeight)
            val width = if (round) diameter else minOf(maxWidth, maxHeight * 1.2f)
            val height = if (round) diameter else minOf(maxHeight, maxWidth * 1.25f)
            val gridWidth = width * if (round) .78f else .94f
            val gridFraction = if (round) .52f else .54f
            val cell = minOf(gridWidth / 7, height * gridFraction / weeks) * .96f
            val accent = MaterialTheme.colorScheme.primary
            // 尺寸已经反映系统和应用的显示缩放，字号再按格子的物理上限约束。
            val titleSize = with(density) { (diameter * if (round) .056f else .07f).toSp() }
            val weekdaySize = with(density) { (diameter * if (round) .048f else .056f).toSp() }
            val daySize = minOf(cell * .65f, diameter * .067f)
            val arrow = diameter * if (round) .116f else .14f
            val margin = if (round) .067f else .025f
            Column(
                modifier = Modifier.width(width).height(height),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(margin))
                Row(
                    Modifier.weight(if (round) .127f else .15f).fillMaxWidth(if (round) .56f else .90f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonthArrow(previous = true, arrow, onPreviousMonth)
                    Text(
                        "${viewingMonth.year}年${viewingMonth.monthValue}月",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        fontSize = titleSize, lineHeight = titleSize * 1.2f,
                        textAlign = TextAlign.Center, maxLines = 1,
                    )
                    MonthArrow(previous = false, arrow, onNextMonth)
                }
                if (!round) Spacer(Modifier.weight(.01f))
                Row(Modifier.weight(if (round) .078f else .09f).width(gridWidth),
                    verticalAlignment = Alignment.CenterVertically) {
                    weekdays.forEachIndexed { i, weekday ->
                        Text(
                            weekday, Modifier.weight(1f), textAlign = TextAlign.Center,
                            fontSize = weekdaySize, lineHeight = weekdaySize * 1.15f,
                            color = if (i == 0 || i == 6) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(Modifier.weight(gridFraction).width(gridWidth)) {
                    repeat(weeks) { week ->
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            repeat(7) { column ->
                                val day = week * 7 + column - start + 1
                                if (day !in 1..days) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    val date = viewingMonth.atDay(day)
                                    CalendarDay(
                                        date, date == today, date == selectedDate, day in eventDays,
                                        cell, daySize, Modifier.weight(1f).fillMaxHeight(),
                                    ) {
                                        AppHaptics.click(context, intensity, haptic)
                                        onSelectDate(date)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(.01f))
                Row(
                    Modifier.weight(if (round) .131f else .15f).fillMaxWidth(if (round) .50f else .78f),
                    horizontalArrangement = Arrangement.spacedBy(diameter * .025f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (reset in listOf(true, false)) {
                        KPopCard(
                            modifier = Modifier.weight(1f).fillMaxHeight().semantics { role = Role.Button },
                            shape = CircleShape, contentAlignment = Alignment.Center,
                            innerPaddingValues = PaddingValues(0.dp),
                            onClick = if (reset) onResetToday else onDismiss,
                        ) {
                            Text(
                                if (reset) "今天" else "关闭",
                                fontSize = titleSize, lineHeight = titleSize * 1.2f, maxLines = 1,
                                fontWeight = FontWeight.Medium, color = if (reset) accent else Color.White,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(margin))
            }
        }
    }
}

@Composable
private fun MonthArrow(previous: Boolean, diameter: Dp, onClick: () -> Unit) {
    KPopCard(
        modifier = Modifier.size(diameter).semantics {
            role = Role.Button
            contentDescription = if (previous) "上个月" else "下个月"
        },
        onClick = onClick, shape = CircleShape, innerPaddingValues = PaddingValues(0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(diameter * .48f)) {
            val dx = size.width * if (previous) 1f else -1f
            val tip = Offset(center.x - dx * .14f, center.y)
            val x = center.x + dx * .14f
            drawLine(Color.White, Offset(x, size.height * .21f), tip, size.width * .125f, StrokeCap.Round)
            drawLine(Color.White, tip, Offset(x, size.height * .79f), size.width * .125f, StrokeCap.Round)
        }
    }
}

@Composable
private fun CalendarDay(
    date: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    hasEvent: Boolean,
    diameter: Dp,
    daySize: Dp,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val fontSize = with(LocalDensity.current) { daySize.toSp() }
    val interaction = remember { MutableInteractionSource() }
    val indicator = when {
        isSelected -> Modifier.background(colors.primary, CircleShape)
        isToday -> Modifier.border(BorderStroke(1.dp, colors.primary), CircleShape)
        else -> Modifier
    }
    Box(
        modifier.semantics {
            selected = isSelected
            contentDescription = buildString {
                append("${date.year}年${date.monthValue}月${date.dayOfMonth}日")
                if (isToday) append("，今天")
                if (hasEvent) append("，有纪念日")
            }
        }.wearPressFeedback(interaction).clickable(
            interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(diameter).then(indicator), contentAlignment = Alignment.Center) {
            Text(
                date.dayOfMonth.toString(), modifier = Modifier.offset(y = -diameter * .045f),
                style = MaterialTheme.typography.bodySmall, fontSize = fontSize,
                lineHeight = fontSize * 1.05f, maxLines = 1,
                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) colors.onPrimary else Color.White,
            )
            if (hasEvent) {
                Box(
                    Modifier.align(Alignment.BottomCenter).offset(y = -diameter * if (isToday) .095f else .06f)
                        .size(diameter * .11f)
                        .background(if (isSelected) colors.onPrimary else Color(0xFFFFBD55), CircleShape)
                )
            }
        }
    }
}
