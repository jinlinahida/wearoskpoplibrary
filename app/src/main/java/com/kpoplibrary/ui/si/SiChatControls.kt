package com.kpoplibrary.ui.si

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.ui.CardBackgroundColor
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.KPopCardDefaults
import com.kpoplibrary.ui.LocalAnimationsEnabled
import com.kpoplibrary.ui.SearchIcon
import com.kpoplibrary.ui.wearClickable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// 圆形表盘按六点钟方向及其两侧各 37° 放置控件。用较大的触控范围计算半径。
internal class ChatArc(diameter: Dp, screenHeight: Dp, hasDraft: Boolean) {
    val target = (diameter * .215f).coerceIn(36.dp, 46.dp).coerceAtMost(diameter * .225f)
    val button = (diameter * .17f).coerceIn(28.dp, 37.dp).coerceAtMost(target)
    private val radius = (diameter - target) / 2 - 1.dp
    private val angle = Math.toRadians(37.0)
    val horizontal = radius * sin(angle).toFloat()
    val lift = radius * (1f - cos(angle).toFloat())
    val inset = (screenHeight - diameter) / 2 + 1.dp
    val draftHeight = if (hasDraft) 39.dp else 0.dp
    val height = inset + target + lift + draftHeight
}

@Composable
internal fun ChatComposer(
    draft: String,
    followUp: Boolean,
    busy: Boolean,
    control: Dp,
    arc: ChatArc?,
    onChange: (String) -> Unit,
    onSend: () -> Unit,
    searchEnabled: Boolean?,
    onToggleSearch: () -> Unit,
    onStop: () -> Unit,
    onOptions: () -> Unit,
    onHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val hint = stringResource(if (followUp) R.string.si_chat_follow_up else R.string.si_ask_placeholder)
    // 欢迎页沿用右侧按键位置。输入后切回发送，对话中从「…」查看历史。
    val action = when {
        busy -> ChatIcon.Stop
        !followUp && draft.isEmpty() -> ChatIcon.History
        arc == null && followUp && draft.isBlank() -> ChatIcon.More
        else -> ChatIcon.Send
    }
    val actionEnabled = action != ChatIcon.Send || draft.isNotBlank()
    fun finishEditing() {
        keyboard?.hide()
        focus.moveFocus(FocusDirection.Exit)
    }
    fun invoke(icon: ChatIcon) {
        finishEditing()
        when (icon) {
            ChatIcon.Send -> onSend()
            ChatIcon.Stop -> onStop()
            ChatIcon.History -> onHistory()
            ChatIcon.Sources -> onToggleSearch()
            else -> onOptions()
        }
    }

    @Composable
    fun Field(modifier: Modifier, decoration: @Composable (@Composable () -> Unit) -> Unit) {
        BasicTextField(
            value = draft,
            onValueChange = onChange,
            modifier = modifier.semantics { contentDescription = hint },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { finishEditing() }),
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = Color.White, fontSize = 13.sp, letterSpacing = 0.sp,
            ),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = decoration,
        )
    }

    if (arc != null) {
        Box(modifier.height(arc.height).padding(bottom = arc.inset)) {
            // 草稿与键盘图标共用一个真实输入框，第一笔输入后仍保留焦点与光标。
            val editing = draft.isNotEmpty()
            val draftBarHeight = arc.draftHeight - 3.dp
            val fieldSize = if (editing) Modifier.fillMaxWidth(.8f).height(arc.height - arc.inset)
                else Modifier.size(arc.target)
            Field(Modifier.align(Alignment.BottomCenter).then(fieldSize)) { editor ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        if (editing) Modifier.align(Alignment.TopCenter).fillMaxWidth()
                            .height(draftBarHeight)
                            .border(KPopCardDefaults.borderStroke, CircleShape)
                            .background(CardBackgroundColor, CircleShape)
                            .padding(start = if (searchEnabled == null) 11.dp else 40.dp, end = 11.dp)
                        else Modifier.size(arc.target),
                        contentAlignment = Alignment.CenterStart,
                    ) { editor() }
                    Box(Modifier.size(arc.target), contentAlignment = Alignment.Center) {
                        ChatKeyFace(ChatIcon.Keyboard, arc.button, colors.primary)
                    }
                }
            }
            if (searchEnabled != null) {
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth(.8f).height(draftBarHeight)) {
                    ActionCircle(
                        icon = ChatIcon.Sources,
                        diameter = 26.dp,
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 2.dp)
                            .size(36.dp, draftBarHeight),
                        searchEnabled = searchEnabled,
                        onAction = ::invoke,
                    )
                }
            }
            val side = Modifier.align(Alignment.BottomCenter)
            ActionCircle(
                icon = if (followUp) ChatIcon.More else ChatIcon.Settings,
                diameter = arc.button,
                modifier = side.offset(x = -arc.horizontal, y = -arc.lift).size(arc.target),
                onAction = ::invoke,
            )
            ActionCircle(
                icon = action,
                diameter = arc.button,
                enabled = actionEnabled,
                modifier = side.offset(x = arc.horizontal, y = -arc.lift).size(arc.target),
                onAction = ::invoke,
            )
        }
        return
    }

    Row(
        modifier = modifier.height(control),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searchEnabled != null) {
            ActionCircle(
                ChatIcon.Sources, control, Modifier.size(control),
                searchEnabled = searchEnabled, onAction = ::invoke,
            )
        }
        Field(Modifier.weight(1f).height(control)) { editor ->
            KPopCard(
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                innerPaddingValues = PaddingValues(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChatGlyph(ChatIcon.Keyboard, colors.primary, Modifier.size(if (followUp) 23.dp else 18.dp))
                        if (!followUp) {
                            val style = MaterialTheme.typography.labelMedium.copy(color = colors.onSurface)
                            BasicText(hint, style = style, maxLines = 1,
                                autoSize = TextAutoSize.StepBased(11.sp, style.fontSize, .5.sp))
                        }
                    }
                }
                editor()
            }
        }
        ActionCircle(action, control, Modifier.size(control), enabled = actionEnabled, onAction = ::invoke)
    }
}

// 视觉表面复用全局卡片的半透明底和渐变边框。外层保留较大的触控范围与输入焦点。
@Composable
private fun ChatKeyFace(icon: ChatIcon, diameter: Dp, tint: Color, surface: Color = CardBackgroundColor) {
    KPopCard(
        modifier = Modifier.size(diameter),
        shape = CircleShape,
        backgroundColor = surface,
        innerPaddingValues = PaddingValues(0.dp),
        contentAlignment = Alignment.Center,
    ) {
        ChatGlyph(icon, tint, Modifier.size(diameter * if (icon == ChatIcon.Keyboard) .63f else .55f))
    }
}

@Composable
private fun ActionCircle(
    icon: ChatIcon,
    diameter: Dp,
    modifier: Modifier,
    enabled: Boolean = true,
    searchEnabled: Boolean? = null,
    onAction: (ChatIcon) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(when (icon) {
        ChatIcon.Send -> R.string.si_chat_send
        ChatIcon.Stop -> R.string.si_stop
        ChatIcon.Settings -> R.string.si_settings_title
        ChatIcon.History -> R.string.si_history_title
        ChatIcon.Sources -> R.string.si_search
        else -> R.string.si_chat_more
    })
    val status = stringResource(R.string.si_chat_replying)
    val searchStatus = searchEnabled?.let { stringResource(if (it) R.string.si_search_on else R.string.si_search_off) }
    val surface = when {
        searchEnabled == true -> colors.primary
        icon == ChatIcon.Send && enabled -> colors.primary
        icon == ChatIcon.Stop -> colors.onSurface
        else -> CardBackgroundColor
    }
    val tint = when {
        searchEnabled == true -> colors.onPrimary
        !enabled -> colors.onSurface.copy(alpha = .48f)
        icon == ChatIcon.Send -> colors.onPrimary
        icon == ChatIcon.Stop -> colors.surfaceContainer
        else -> colors.onSurface
    }
    Box(
        modifier = modifier.semantics {
            role = Role.Button
            contentDescription = label
            if (!enabled) disabled()
            if (icon == ChatIcon.Stop) stateDescription = status
            if (searchStatus != null) stateDescription = searchStatus
        }.then(if (enabled) Modifier.wearClickable { onAction(icon) } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        ChatKeyFace(icon, diameter, tint, surface)
    }
}

@Composable
internal fun ChatThinking(searching: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    val status = stringResource(if (searching) R.string.si_ask_searching else R.string.si_chat_waiting)
    Row(
        modifier = Modifier.height(18.dp).semantics { contentDescription = status },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searching) SearchIcon(accent, Modifier.size(16.dp))
        val step = if (LocalAnimationsEnabled.current) {
            val transition = rememberInfiniteTransition(label = "reply pending")
            transition.animateFloat(
                initialValue = -1f, targetValue = 3f,
                animationSpec = infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing), RepeatMode.Restart),
                label = "typing",
            )
        } else null
        Canvas(Modifier.size(20.dp, 12.dp)) {
            val phase = step?.value ?: 1f
            repeat(3) { i ->
                val amount = (1f - abs(phase - i)).coerceAtLeast(0f)
                drawCircle(accent.copy(alpha = .55f + .45f * amount), 2.dp.toPx(),
                    Offset((3 + 7 * i).dp.toPx(), center.y - 2.dp.toPx() * amount))
            }
        }
    }
}

@Composable
internal fun ChatOptions(
    canRegenerate: Boolean,
    busy: Boolean,
    onRetry: () -> Unit,
    onNewChat: () -> Unit,
    onHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val height = if (busy) 42.dp else ((maxHeight - 24.dp) / 4).coerceAtMost(42.dp)
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (busy) ChatOption(ChatIcon.Stop, stringResource(R.string.si_stop), onRetry, height)
            else ChatOption(ChatIcon.Retry,
                stringResource(if (canRegenerate) R.string.si_chat_regenerate else R.string.si_retry), onRetry, height)
            ChatOption(ChatIcon.New, stringResource(R.string.si_ask_new_chat), onNewChat, height)
            if (!busy) ChatOption(ChatIcon.History, stringResource(R.string.si_history_title), onHistory, height)
            KPopCard(
                modifier = Modifier.height(height.coerceAtMost(36.dp)), onClick = onDismiss, shape = CircleShape,
                borderColor = Color.Transparent, backgroundColor = Color.Transparent,
                innerPaddingValues = PaddingValues(horizontal = 15.dp), contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.si_cancel),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ChatOption(icon: ChatIcon, label: String, onClick: () -> Unit, height: Dp) {
    KPopCardButton(
        modifier = Modifier.fillMaxWidth(.72f).height(height),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChatGlyph(icon, MaterialTheme.colorScheme.primary, Modifier.size(18.dp))
            val style = MaterialTheme.typography.labelMedium.copy(color = Color.White)
            BasicText(label, style = style, maxLines = 1,
                autoSize = TextAutoSize.StepBased(10.sp, style.fontSize, .5.sp))
        }
    }
}
