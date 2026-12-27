package com.kpoplibrary.ui.si

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.kpoplibrary.R
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.LocalAnimationsEnabled
import com.kpoplibrary.ui.LocalHapticEnabled
import com.kpoplibrary.ui.LocalRotaryEnabled
import com.kpoplibrary.ui.LocalRoundMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun SiChatScreen(
    vm: SiAskViewModel,
    state: SiAskUiState,
    providerChanged: Boolean,
    searchSupported: Boolean,
    openSiSettings: () -> Unit,
    openHistory: () -> Unit,
) {
    val turns by vm.chatTurns.collectAsStateWithLifecycle()
    val draft by vm.question.collectAsStateWithLifecycle()
    val lastId = turns.lastOrNull()?.id
    val busy = state is SiAskUiState.Asking || state is SiAskUiState.Streaming
    var options by remember(lastId) { mutableStateOf(false) }
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val rotary = if (LocalRotaryEnabled.current) {
        Modifier.requestFocusOnHierarchyActive().rotaryScrollable(
            behavior = RotaryScrollableDefaults.behavior(
                scrollableState = list, flingBehavior = null, hapticFeedbackEnabled = LocalHapticEnabled.current,
            ),
            focusRequester = focus,
        )
    } else Modifier

    val density = LocalDensity.current
    ScreenScaffold(
        scrollState = list,
        timeText = { if (!options) TimeText() },
        scrollIndicator = { if (!options && list.isScrollInProgress) ScrollIndicator(list) },
    ) {
        val round = LocalRoundMode.current
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).then(if (options) Modifier else rotary)) {
            val small = maxWidth < 180.dp
            val compact = turns.isNotEmpty() && draft.isEmpty()
            val clockHeight = with(density) { 19.sp.toDp() } + 10.dp
            val top = if (round) (maxHeight * .16f).coerceAtLeast(clockHeight) else 26.dp
            val arc = if (round) ChatArc(minOf(maxWidth, maxHeight), maxHeight, draft.isNotEmpty()) else null
            val control = if (small) 38.dp else 40.dp
            val reserved = (arc?.height ?: (control + 10.dp)) + 6.dp
            val available = (maxHeight - top - reserved).coerceAtLeast(0.dp)
            val messageStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = if (small) 13.sp else 13.5.sp,
                lineHeight = if (small) 17.sp else 18.5.sp,
                letterSpacing = 0.sp,
            )
            val gap = 6.dp
            val anchor = with(density) { messageStyle.lineHeight.toDp() } + 10.dp + gap
            val replyHeight = if (round) {
                (available - anchor - if (small) 6.dp else 11.dp).coerceAtLeast(0.dp)
            } else 0.dp
            val animate = LocalAnimationsEnabled.current
            var positionedId by rememberSaveable { mutableStateOf<Long?>(null) }
            LaunchedEffect(lastId) {
                // 从历史记录返回时沿用列表的滚动位置。
                if (positionedId == lastId) return@LaunchedEffect
                positionedId = lastId
                if (lastId == null) list.scrollToItem(0)
                else with(density) {
                    list.showAnswer(turns.lastIndex * 2 + 1, anchor.roundToPx(), available.roundToPx(), animate)
                }
            }
            if (options) {
                BackHandler { options = false }
                ChatOptions(
                    canRegenerate = state is SiAskUiState.Completed && state.text.isNotBlank(),
                    busy = busy,
                    onRetry = {
                        options = false
                        if (busy) vm.stop() else vm.retry()
                    },
                    onNewChat = vm::newChat,
                    onHistory = {
                        options = false
                        openHistory()
                    },
                    onDismiss = { options = false },
                )
                return@BoxWithConstraints
            }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize()
                    .padding(top = top - 5.dp, bottom = reserved - 5.dp)
                    .chatEdges(),
                contentPadding = PaddingValues(
                    horizontal = if (round) 12.dp else 10.dp,
                    vertical = 5.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(gap, Alignment.Bottom),
            ) {
                if (turns.isEmpty()) {
                    item(key = "welcome") {
                        ChatWelcome(
                            height = available.coerceAtLeast(36.dp),
                            providerChanged = providerChanged,
                            searchSupported = searchSupported,
                            onDismiss = vm::dismissProviderNotice,
                            onHistory = openHistory,
                            error = (state as? SiAskUiState.Failed)?.error?.message,
                        )
                    }
                }
                turns.forEachIndexed { index, turn ->
                    val latest = index == turns.lastIndex
                    item(key = "question-${turn.id}") {
                        ChatQuestion(turn.question, messageStyle, separate = index > 0)
                    }
                    item(key = "answer-${turn.id}") {
                        // 只让最后一条答复接收流式更新，已结束的轮次保留各自的状态和来源。
                        Box(Modifier.heightIn(min = if (latest) replyHeight else 0.dp)) {
                            ChatReply(
                                reply = if (latest && state is SiAskUiState.Streaming) state else turn.reply,
                                interrupted = turn.interrupted,
                                style = messageStyle,
                                onRetry = if (latest && !busy) vm::retry else null,
                                onOptions = if (latest && !busy) ({ options = true }) else null,
                            )
                        }
                    }
                }
            }
            ChatComposer(
                draft = draft,
                followUp = turns.isNotEmpty(),
                busy = busy,
                control = control,
                arc = arc,
                onChange = vm::updateQuestion,
                onSend = vm::submit,
                onStop = vm::stop,
                onOptions = { if (turns.isEmpty()) openSiSettings() else options = true },
                modifier = Modifier.align(Alignment.BottomCenter).then(
                    if (arc != null) Modifier.fillMaxWidth()
                    else Modifier.padding(bottom = 10.dp).then(
                        if (compact) Modifier.size(control * 2.7f, control) else Modifier.fillMaxWidth(.9f),
                    ),
                ),
            )
        }
    }
}

// 定位到问答交界。回答长到占满视口时，最多让出一次问题的高度。
// 一旦用户动过列表，就始终保留其阅读位置。
private suspend fun LazyListState.showAnswer(index: Int, anchor: Int, viewport: Int, animate: Boolean) {
    scrollToItem(index, -anchor)
    val first = firstVisibleItemIndex
    val offset = firstVisibleItemScrollOffset
    val shouldReadFromTop = snapshotFlow {
        val answer = layoutInfo.visibleItemsInfo.lastOrNull()
        when {
            isScrollInProgress || firstVisibleItemIndex != first || firstVisibleItemScrollOffset != offset -> false
            answer?.index == index && answer.size >= viewport -> true
            else -> null
        }
    }.first { it != null }
    if (shouldReadFromTop == true) {
        if (animate) animateScrollToItem(index) else scrollToItem(index)
    }
}

// 列表只占时钟与输入栏之间的空间，淡出正在滚动的边缘文字。
private fun Modifier.chatEdges() = drawWithCache {
    val edge = (5.dp.toPx() / size.height).coerceAtMost(.5f)
    val fade = Brush.verticalGradient(
        0f to Color.Black, edge to Color.Transparent,
        1f - edge to Color.Transparent, 1f to Color.Black,
    )
    onDrawWithContent {
        drawContent()
        drawRect(fade)
    }
}

@Composable
private fun ChatWelcome(
    height: Dp,
    providerChanged: Boolean,
    searchSupported: Boolean,
    onDismiss: () -> Unit,
    onHistory: () -> Unit,
    error: String?,
) {
    val buttonHeight = (height * .34f).coerceIn(34.dp, 40.dp)
    val titleStyle = MaterialTheme.typography.titleMedium
    val markSpace = height - buttonHeight - 8.dp - with(LocalDensity.current) { titleStyle.lineHeight.toDp() }
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = height),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        when {
            providerChanged -> KPopCard(
                onClick = onDismiss, borderColor = Color.Transparent,
                backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.si_ask_provider_changed),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.si_ask_dismiss),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            error != null -> SiNoteText(error, isError = true)
            else -> {
                if (markSpace >= 30.dp && searchSupported) {
                    SiChatMark(Modifier.size(markSpace.coerceAtMost(56.dp)))
                    Text(stringResource(R.string.si_ask_title), style = titleStyle)
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SiChatMark(Modifier.size(29.dp))
                        Text(stringResource(R.string.si_ask_title), style = titleStyle)
                    }
                }
                if (!searchSupported) SiNoteText(stringResource(R.string.si_chat_offline), isError = false)
            }
        }
        ChatOption(
            ChatIcon.History, stringResource(R.string.si_history_title), onHistory,
            height = buttonHeight,
        )
    }
}

@Composable
private fun ChatBubble(
    outgoing: Boolean,
    separate: Boolean = false,
    onOptions: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val outline = if (outgoing) RoundedCornerShape(17.dp, 17.dp, 5.dp, 17.dp)
        else RoundedCornerShape(17.dp, 17.dp, 17.dp, 5.dp)
    val action = if (onOptions == null) Modifier else Modifier.chatClick(
        label = stringResource(R.string.si_chat_more), onClick = onOptions,
    )
    Box(
        modifier = Modifier.fillMaxWidth().padding(
            start = if (outgoing) 18.dp else 0.dp,
            end = if (outgoing) 5.dp else 12.dp,
            top = if (separate) 10.dp else 0.dp,
        ),
        contentAlignment = if (outgoing) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Column(
            modifier = Modifier.background(if (outgoing) colors.primary else Color(0xFF262629), outline)
                .then(action).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            content = { content() },
        )
    }
}

@Composable
internal fun ChatQuestion(question: String, style: TextStyle, separate: Boolean) {
    ChatBubble(outgoing = true, separate = separate) {
        Text(question, style = style, color = MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
internal fun ChatReply(
    reply: SiAskUiState,
    style: TextStyle,
    interrupted: SiAskUiState.Streaming? = null,
    onRetry: (() -> Unit)? = null,
    onOptions: (() -> Unit)? = null,
) {
    val completed = reply as? SiAskUiState.Completed
    val streamed = reply as? SiAskUiState.Streaming ?: interrupted
    val text = completed?.text ?: streamed?.text.orEmpty()
    val citations = completed?.citations ?: streamed?.citations.orEmpty()
    val busy = reply is SiAskUiState.Asking || reply is SiAskUiState.Streaming
    ChatBubble(outgoing = false, onOptions = onOptions) {
        if (citations.isNotEmpty()) {
            CitedAnswer(text, style, citations)
        } else if (text.isNotBlank()) {
            Text(text, style = style, color = Color.White)
        }
        when {
            busy && (text.isBlank() || streamed?.searching == true) -> ChatThinking(streamed?.searching == true)
            reply is SiAskUiState.Failed -> SiNoteText(reply.error.message, isError = true)
            reply is SiAskUiState.Cancelled -> SiNoteText(stringResource(R.string.si_ask_cancelled), isError = false)
            completed?.filtered == true -> SiNoteText(stringResource(R.string.si_ask_filtered), isError = true)
            completed?.truncated == true -> SiNoteText(stringResource(R.string.si_ask_truncated), isError = false)
            completed?.unfinished == true -> SiNoteText(stringResource(R.string.si_ask_unfinished), isError = false)
        }
        if (completed?.historySaveFailed == true) {
            SiNoteText(stringResource(R.string.si_history_save_error), isError = true)
        }
        if (onRetry != null && (reply is SiAskUiState.Failed || reply is SiAskUiState.Cancelled)) {
            Row(
                Modifier.chatClick(onClick = onRetry).heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                ChatGlyph(ChatIcon.Retry, MaterialTheme.colorScheme.primary, Modifier.size(15.dp))
                Text(stringResource(R.string.si_retry), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun CitedAnswer(text: String, style: TextStyle, citations: List<SiCitation>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val firstSource = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val action = stringResource(if (expanded) R.string.si_chat_hide_sources else R.string.si_chat_show_sources)
    val label = stringResource(R.string.si_chat_sources, citations.size)
    val color = MaterialTheme.colorScheme.primary
    // 把来源放在句尾，短回答不用为展开按钮多占一整行。
    val badge = InlineTextContent(Placeholder(3.3.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) {
        Row(
            Modifier.fillMaxSize().semantics { contentDescription = label }
                .chatClick(label = action) {
                    expanded = !expanded
                    if (expanded) scope.launch {
                        withFrameNanos { }
                        firstSource.bringIntoView()
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChatGlyph(ChatIcon.Sources, color, Modifier.size(13.dp))
            Text(citations.size.toString(), color = color, style = MaterialTheme.typography.labelSmall)
            ChatGlyph(if (expanded) ChatIcon.Collapse else ChatIcon.Expand, color, Modifier.size(12.dp))
        }
    }
    BasicText(
        text = buildAnnotatedString {
            append(text)
            appendInlineContent("sources")
        },
        style = style.copy(color = Color.White),
        inlineContent = mapOf("sources" to badge),
    )
    if (expanded) citations.forEachIndexed { index, citation ->
        Column(if (index == 0) Modifier.bringIntoViewRequester(firstSource) else Modifier) {
            Text(citation.title ?: citation.url, style = MaterialTheme.typography.bodySmall)
            SiNoteText(hostOf(citation.url), isError = false)
        }
    }
}
