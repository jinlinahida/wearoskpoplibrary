package com.kpoplibrary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SwipeToDismissBox
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import kotlin.math.abs

// 视觉上只有一行小字，手指仍能点到文字周围的留白。
private val LinkTouchHeight = 48.dp

private data class Celebration(
    val key: String,
    val name: String,
    val birthday: Boolean,
    val years: Int,
    val bias: Boolean,
)

private fun FavoriteAlertInfo.celebrations() = buildList {
    val nameCounts = favoriteBirthdays.groupingBy { it.name }.eachCount()
    favoriteBirthdays.forEach { artist ->
        // 平年的 2 月 28 日是提前提醒，不能把尚未更新的周岁写在祝福上。
        val age = if (artist.isLeapDaySpecial) 0 else artist.age
        // 同一天可能有同名艺人，也可能收藏了同一艺人的不同团体档案。
        val name = if (nameCounts.getValue(artist.name) > 1 && !artist.groupName.isNullOrBlank()) {
            "${artist.name} · ${artist.groupName}"
        } else artist.name
        add(Celebration("artist/${artist.id}", name, true, age, artist.isBias))
    }
    favoriteDebuts.forEach { group ->
        add(Celebration("group/${group.id}", group.name, false, group.anniversaryYears, group.isBias))
    }
}.sortedByDescending { it.bias }

@Composable
internal fun FavoriteAnniversaryDialog(
    alert: FavoriteAlertInfo,
    onGoToDaysMatter: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (alert.totalCount == 0) return
    BackHandler(onBack = onDismiss)
    val closeLabel = stringResource(R.string.celebration_dismiss)
    SwipeToDismissBox(
        onDismissed = onDismiss,
        modifier = Modifier.semantics {
            dismiss(closeLabel) {
                onDismiss()
                true
            }
        },
    ) { background ->
        if (!background) CelebrationContent(alert, onGoToDaysMatter)
    }
}

@Composable
private fun CelebrationContent(alert: FavoriteAlertInfo, onGoToDaysMatter: () -> Unit) {
    val entries = remember(alert) { alert.celebrations() }
    val single = entries.singleOrNull()
    val title = stringResource(when {
        alert.favoriteDebuts.isEmpty() -> R.string.celebration_birthdays
        alert.favoriteBirthdays.isEmpty() -> R.string.celebration_debuts
        else -> R.string.celebration_today
    })
    val list = key(alert.date) { rememberLazyListState() }
    var revealed by remember(alert.date) { mutableStateOf(false) }
    val viewLabel = stringResource(R.string.celebration_view)
    val linkHeight by animateDpAsState(
        targetValue = if (revealed) LinkTouchHeight else 0.dp,
        animationSpec = if (LocalAnimationsEnabled.current) tween(220) else snap(),
        label = "anniversaryLinkHeight",
    )
    val rotary = if (LocalRotaryEnabled.current) {
        Modifier.requestFocusOnHierarchyActive().onPreRotaryScrollEvent {
            if (it.verticalScrollPixels != 0f) revealed = true
            false
        }.rotaryScrollable(
            behavior = RotaryScrollableDefaults.behavior(
                scrollableState = list, flingBehavior = null, hapticFeedbackEnabled = LocalHapticEnabled.current,
            ),
            focusRequester = remember { FocusRequester() },
        )
    } else Modifier

    ScreenScaffold(
        scrollState = list,
        timeText = {},
        scrollIndicator = { if (list.isScrollInProgress) ScrollIndicator(list) },
    ) {
        TopSpotlightBackground(
            LocalThemeColor.current,
            Modifier.semantics {
                paneTitle = title
                // 读屏手势由系统接管，提供无需先滑动的等价操作。
                if (!revealed) customActions = listOf(CustomAccessibilityAction(viewLabel) {
                    onGoToDaysMatter()
                    true
                })
            }.pointerInput(alert.date) {
                // 只观察手势，让纵向名单滚动和右滑关闭照常接收触摸。单人时内容可能不足一屏。
                val threshold = maxOf(viewConfiguration.touchSlop * 2, 14.dp.toPx())
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    while (!revealed) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val point = event.changes.singleOrNull() ?: break
                        if (!point.pressed || point.id != down.id) break
                        val distance = point.position - down.position
                        val dx = abs(distance.x)
                        val dy = abs(distance.y)
                        if (maxOf(dx, dy) >= threshold) {
                            if (dy > dx * 1.25f) revealed = true
                            break
                        }
                    }
                }
            },
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val round = LocalRoundMode.current
                val small = minOf(maxWidth, maxHeight) < 180.dp
                val bottom = if (round) 0.dp else 8.dp
                val density = LocalDensity.current
                // 系统字号与应用缩放可叠加。先给文字和操作区留出位置，再分配插画高度。
                val screenWidth = maxWidth
                fun sizeForScreen(normal: TextUnit, fraction: Float): TextUnit = with(density) {
                    minOf(normal.toDp(), screenWidth * fraction).toSp()
                }
                val nameSize = sizeForScreen(if (small) 20.sp else 24.sp, .145f)
                val messageSize = sizeForScreen(if (small) 13.sp else 15.sp, .095f)
                val side = when {
                    round && screenWidth < 155.dp -> 14.dp
                    single != null -> 10.dp
                    round -> 14.dp
                    else -> 12.dp
                }
                val listTop = when {
                    single == null && round -> screenWidth * .105f
                    small || single == null -> 8.dp
                    else -> 14.dp
                }
                val listBottom = if (single == null) 10.dp else 4.dp
                val available = maxHeight - bottom - linkHeight - listTop - listBottom
                val illustration = minOf(maxHeight * .31f, 70.dp)

                // 首屏完全留给祝福。滑动后名单与文字入口各自占位，最后一项也能完整滚出。
                Column(
                    modifier = Modifier.fillMaxSize().padding(bottom = bottom),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f).then(rotary).listEdges(list),
                        state = list,
                        contentPadding = PaddingValues(start = side, end = side, top = listTop, bottom = listBottom),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (small) 4.dp else 6.dp, Alignment.CenterVertically),
                    ) {
                        if (single != null) {
                            item(key = single.key) {
                                SingleCelebration(single, nameSize, messageSize, available, illustration)
                            }
                        } else {
                            item(key = "title") {
                                val size = sizeForScreen(16.sp, .082f)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.semantics(mergeDescendants = true) { heading() },
                                ) {
                                    val style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = size, lineHeight = size * 1.25f,
                                    )
                                    Text(title, style = style, modifier = Modifier.alignByBaseline())
                                    Text(
                                        stringResource(R.string.celebration_count, entries.size),
                                        style = style, color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.alignByBaseline(),
                                    )
                                }
                            }
                            items(entries, key = { it.key }) { event ->
                                KPopCard(
                                    Modifier.fillMaxWidth(), contentAlignment = Alignment.Center,
                                    innerPaddingValues = PaddingValues(horizontal = 8.dp, vertical = if (small) 5.dp else 10.dp),
                                ) {
                                    CelebrationLabel(event, sizeForScreen(16.sp, .107f), sizeForScreen(12.sp, .086f))
                                }
                            }
                        }
                    }
                    if (linkHeight > 0.dp) {
                        CalendarLink(
                            compact = round && small, fontSize = sizeForScreen(11.sp, .078f),
                            onClick = onGoToDaysMatter,
                            modifier = Modifier.height(linkHeight).wrapContentHeight(Alignment.Top, unbounded = true)
                                .graphicsLayer { alpha = linkHeight / LinkTouchHeight },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleCelebration(
    event: Celebration, nameSize: TextUnit, messageSize: TextUnit, available: Dp, illustration: Dp,
) {
    // 先按实际字体测量姓名与祝福。长团名换行时缩小插画，再长仍可滚动读完。
    Layout(content = {
        CelebrationArt(event.birthday, illustration)
        CelebrationLabel(event, nameSize, messageSize)
    }) { (art, label), constraints ->
        val text = label.measure(constraints)
        val space = (available.roundToPx() - text.height - 1).coerceAtLeast(16.dp.roundToPx())
        val icon = art.measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = space))
        layout(text.width, icon.height + text.height) {
            icon.placeRelative((text.width - icon.width) / 2, 0)
            text.placeRelative(0, icon.height)
        }
    }
}

// 只在还有内容的方向淡出。使用透明遮罩保留顶光和按钮间的黑色留白。
private fun Modifier.listEdges(state: LazyListState): Modifier {
    if (!state.canScrollBackward && !state.canScrollForward) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val top = Brush.verticalGradient(
            listOf(Color.Transparent, Color.Black), startY = 6.dp.toPx(), endY = 23.dp.toPx(),
        )
        val bottom = Brush.verticalGradient(
            listOf(Color.Black, Color.Transparent), startY = size.height - 11.dp.toPx(), endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            if (state.canScrollBackward) drawRect(top, blendMode = BlendMode.DstIn)
            if (state.canScrollForward) drawRect(bottom, blendMode = BlendMode.DstIn)
        }
    }
}

// 尝试按单行排下整个名字。达到可读字号下限后允许正常折行，保留全部文字。
private data class PreferSingleLine(val size: TextUnit, val minimum: TextUnit) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        val natural = performLayout(constraints, text, size).multiParagraph.maxIntrinsicWidth
        if (natural <= constraints.maxWidth || size <= minimum) return size
        val factor = (constraints.maxWidth - 1.dp.toPx()) / natural
        val fitted = size * factor
        return if (fitted < minimum) minimum else fitted
    }
}

@Composable
private fun CelebrationLabel(event: Celebration, nameSize: TextUnit, messageSize: TextUnit) {
    // 同时放大字体和应用时，给双行团名留出圆屏上方较窄的安全区。
    val minNameSize = with(LocalDensity.current) { minOf(11.sp.toDp(), 13.5.dp).toSp() }
    val message = when {
        event.birthday && event.years > 0 -> stringResource(R.string.celebration_age, event.years)
        event.birthday -> stringResource(R.string.celebration_birthday)
        event.years > 0 -> stringResource(R.string.celebration_anniversary, event.years)
        else -> stringResource(R.string.celebration_debut)
    }
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (event.bias) BiasHeart()
            BasicText(
                event.name, modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface, letterSpacing = 0.sp, lineHeight = 1.16.em,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                ),
                autoSize = PreferSingleLine(nameSize, minNameSize),
            )
        }
        BasicText(
            message, style = MaterialTheme.typography.bodyMedium.copy(
                letterSpacing = 0.sp, lineHeight = 1.3.em, color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            ),
            autoSize = PreferSingleLine(messageSize, 10.sp),
        )
    }
}

@Composable
private fun CalendarLink(compact: Boolean, fontSize: TextUnit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint = MaterialTheme.colorScheme.secondary.copy(alpha = .8f)
    Row(
        modifier = modifier.height(LinkTouchHeight).wearClickable(onClick = onClick)
            .padding(horizontal = 12.dp).padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = stringResource(if (compact) R.string.celebration_details else R.string.celebration_view),
            style = MaterialTheme.typography.labelSmall.copy(
                color = tint, letterSpacing = 0.sp, lineHeight = 1.3.em,
                fontWeight = FontWeight.Normal,
            ),
            autoSize = PreferSingleLine(fontSize, 11.sp),
        )
        Canvas(Modifier.size(4.dp, 7.dp)) {
            val tip = Offset(size.width, center.y)
            drawLine(tint, Offset.Zero, tip, 1.dp.toPx(), StrokeCap.Round)
            drawLine(tint, tip, Offset(0f, size.height), 1.dp.toPx(), StrokeCap.Round)
        }
    }
}
