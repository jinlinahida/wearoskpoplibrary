package com.kpoplibrary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import java.time.LocalDate
import java.time.YearMonth

/**
 * 借鉴 Samsung Galaxy Watch (One UI Watch) 原生日历风格的微型月历全屏选择面板：
 * - 纯黑 AMOLED 沉浸式背景
 * - 顶部居中显示年月，支持触控箭头与表冠旋转切换月份
 * - 周首日为星期日（日 一 二 三 四 五 六）
 * - 拥有爱豆生日/出道纪念日的日期下方点缀星光小圆点 (Event Dot)
 * - 独立状态标识：今日实心圆底、选中日微光光环、普通日与空槽
 */
@Composable
fun WearMiniCalendar(
    viewingMonth: YearMonth,
    selectedDate: LocalDate,
    eventDays: Set<Int>,
    onSelectDate: (LocalDate) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onResetToday: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val hapticEnabled = LocalHapticEnabled.current
    val intensity = LocalHapticIntensity.current
    val themeColor = LocalThemeColor.current
    val rotaryEnabled = LocalRotaryEnabled.current

    val focusRequester = remember { FocusRequester() }
    var accumulatedScroll by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val rotaryModifier = if (rotaryEnabled) {
        Modifier
            .focusRequester(focusRequester)
            .focusable()
            .onRotaryScrollEvent { event ->
                accumulatedScroll += event.verticalScrollPixels
                if (accumulatedScroll >= 40f) {
                    accumulatedScroll = 0f
                    if (hapticEnabled) AppHaptics.tick(context, intensity, true)
                    onNextMonth()
                    true
                } else if (accumulatedScroll <= -40f) {
                    accumulatedScroll = 0f
                    if (hapticEnabled) AppHaptics.tick(context, intensity, true)
                    onPreviousMonth()
                    true
                } else {
                    true
                }
            }
    } else {
        Modifier
    }

    val today = remember { LocalDate.now() }
    val isViewingCurrentMonth = viewingMonth == YearMonth.from(today)
    val isViewingSelectedDateMonth = viewingMonth == YearMonth.from(selectedDate)

    // 以周日为一周起始：SUNDAY -> 0, MONDAY -> 1, ..., SATURDAY -> 6
    val firstDayOfMonth = remember(viewingMonth) { viewingMonth.atDay(1) }
    val startOffset = remember(firstDayOfMonth) { firstDayOfMonth.dayOfWeek.value % 7 }
    val daysInMonth = remember(viewingMonth) { viewingMonth.lengthOfMonth() }
    val totalSlots = startOffset + daysInMonth
    val rowCount = (totalSlots + 6) / 7
    val isSixRows = rowCount >= 6

    // 圆屏与6行月份自适应尺寸：避免小圆屏底部“今/关闭”按钮被裁切
    val cellSize = if (isSixRows) 20.dp else 23.dp
    val headerButtonSize = if (isSixRows) 28.dp else 32.dp
    val headerVerticalPadding = if (isSixRows) 0.dp else 2.dp
    val rowVerticalPadding = if (isSixRows) 0.5.dp else 1.dp
    val spacerBeforeBottom = if (isSixRows) 3.dp else 6.dp
    val columnTopPadding = if (isSixRows) 2.dp else 4.dp

    val weekdays = remember { listOf("日", "一", "二", "三", "四", "五", "六") }
    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.96f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .then(rotaryModifier),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 8.dp, end = 8.dp, top = columnTopPadding, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 1. 顶部月份切换栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = headerVerticalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 上个月按钮
                Box(
                    modifier = Modifier
                        .size(headerButtonSize)
                        .clip(CircleShape)
                        .clickable {
                            if (hapticEnabled) AppHaptics.click(context, intensity, true)
                            onPreviousMonth()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "‹",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 20.sp
                    )
                }

                // 年月标题
                Text(
                    text = "${viewingMonth.year}年 ${viewingMonth.monthValue}月",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                // 下个月按钮
                Box(
                    modifier = Modifier
                        .size(headerButtonSize)
                        .clip(CircleShape)
                        .clickable {
                            if (hapticEnabled) AppHaptics.click(context, intensity, true)
                            onNextMonth()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "›",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 20.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // 2. 星期表头 (日 一 二 三 四 五 六)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                weekdays.forEachIndexed { index, name ->
                    val isWeekend = index == 0 || index == 6
                    Text(
                        text = name,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = if (isWeekend) Color(0xFFEF9A9A) else Color(0xFF9E9E9E)
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // 3. 日历网格
            for (rowIndex in 0 until rowCount) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = rowVerticalPadding),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (colIndex in 0 until 7) {
                        val slotIndex = rowIndex * 7 + colIndex
                        val dayNumber = slotIndex - startOffset + 1

                        if (dayNumber in 1..daysInMonth) {
                            val cellDate = viewingMonth.atDay(dayNumber)
                            val isCellToday = isViewingCurrentMonth && dayNumber == today.dayOfMonth
                            val isCellSelected = isViewingSelectedDateMonth && dayNumber == selectedDate.dayOfMonth
                            val hasEvent = eventDays.contains(dayNumber)

                            CalendarDayCell(
                                dayNumber = dayNumber,
                                isToday = isCellToday,
                                isSelected = isCellSelected,
                                hasEvent = hasEvent,
                                themePrimary = themeColor.primary,
                                themeOnPrimary = themeColor.onPrimary,
                                cellSize = cellSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 1.dp)
                            ) {
                                if (hapticEnabled) AppHaptics.click(context, intensity, true)
                                onSelectDate(cellDate)
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacerBeforeBottom))

            // 4. 底部快捷操作栏 (回到今天 / 关闭)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedDate != today || viewingMonth != YearMonth.from(today)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(themeColor.primaryContainer.copy(alpha = 0.5f))
                            .border(BorderStroke(0.5.dp, themeColor.primary.copy(alpha = 0.6f)), RoundedCornerShape(12.dp))
                            .clickable {
                                if (hapticEnabled) AppHaptics.click(context, intensity, true)
                                onResetToday()
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "今",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = themeColor.onPrimaryContainer,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2C2C2E))
                        .clickable {
                            if (hapticEnabled) AppHaptics.click(context, intensity, true)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "关闭",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    dayNumber: Int,
    isToday: Boolean,
    isSelected: Boolean,
    hasEvent: Boolean,
    themePrimary: Color,
    themeOnPrimary: Color,
    modifier: Modifier = Modifier,
    cellSize: Dp = 24.dp,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }

    val backgroundModifier = when {
        isToday -> Modifier.background(themePrimary, CircleShape)
        isSelected -> Modifier
            .background(themePrimary.copy(alpha = 0.25f), CircleShape)
            .border(BorderStroke(1.2.dp, themePrimary), CircleShape)
        else -> Modifier
    }

    val textColor = when {
        isToday -> themeOnPrimary
        isSelected -> Color.White
        else -> Color.White.copy(alpha = 0.92f)
    }

    val fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
    val fontSize = if (cellSize <= 20.dp) 10.sp else 11.sp
    val dotSize = if (cellSize <= 20.dp) 2.dp else 2.5.dp

    Box(
        modifier = modifier
            .size(cellSize)
            .wearPressFeedback(interactionSource, enabled = true)
            .clip(CircleShape)
            .then(backgroundModifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = dayNumber.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                fontSize = fontSize,
                fontWeight = fontWeight,
                textAlign = TextAlign.Center
            )

            if (hasEvent) {
                val dotColor = if (isToday) themeOnPrimary.copy(alpha = 0.9f) else Color(0xFFFFB300)
                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            } else {
                Spacer(modifier = Modifier.size(dotSize))
            }
        }
    }
}
