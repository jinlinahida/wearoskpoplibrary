package com.kpoplibrary.ui.si

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.composable
import com.kpoplibrary.R
import com.kpoplibrary.si.SiChatHistoryStore
import com.kpoplibrary.si.SiHistoryChat
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.SettingsBackButton
import com.kpoplibrary.ui.WearList
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private const val HISTORY_ROUTE = "si_history?artistId={artistId}"

internal fun NavGraphBuilder.siHistoryRoutes(
    nav: NavHostController,
    store: (Context) -> SiChatHistoryStore = { SiChatHistoryStore(it) },
) {
    @Composable
    fun history(owner: NavBackStackEntry): SiHistoryViewModel {
        val app = LocalContext.current.applicationContext
        return viewModel(owner, factory = viewModelFactory {
            initializer { SiHistoryViewModel(store(app), owner.arguments?.getString("artistId")?.toLongOrNull()) }
        })
    }

    composable(HISTORY_ROUTE, arguments = listOf(navArgument("artistId") {
        type = NavType.StringType
        nullable = true
        defaultValue = null
    })) { entry ->
        SiHistoryScreen(
            vm = history(entry),
            openChat = { nav.navigate("si_history_detail/$it") { launchSingleTop = true } },
            back = { nav.popBackStack() },
        )
    }
    composable("si_history_detail/{chatId}") { entry ->
        val owner = remember(entry) { nav.getBackStackEntry(HISTORY_ROUTE) }
        SiHistoryScreen(
            vm = history(owner),
            chatId = entry.arguments?.getString("chatId"),
            back = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
        )
    }
}

@Composable
private fun SiHistoryScreen(
    vm: SiHistoryViewModel,
    chatId: String? = null,
    openChat: (UUID) -> Unit = {},
    back: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val deleteError by vm.deleteError.collectAsStateWithLifecycle()
    val chats = (state as? SiHistoryState.Ready)?.chats
    val chat = chats?.firstOrNull { it.id.toString() == chatId }
    var confirming by remember(chatId) { mutableStateOf(false) }
    if (chatId != null && chats != null && chat == null) {
        // 删除成功或进程重建后记录已不存在。
        LaunchedEffect(chatId) { back() }
        return
    }
    // 锚定高度固定的标题，解密完成后首张卡片的行数不影响初始位置。
    val height = LocalConfiguration.current.screenHeightDp.dp
    val list = rememberScalingLazyListState(
        initialCenterItemIndex = 0,
        initialCenterItemScrollOffset = with(LocalDensity.current) { (height / 2 - 40.dp).roundToPx() },
    )
    WearList(state = list, scaleItems = chatId == null) {
        item(key = "title") {
            ListHeader {
                Text(
                    if (chat == null) stringResource(R.string.si_history_title)
                    else chat.turns.first().artistName ?: stringResource(R.string.si_ask_title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            state == SiHistoryState.Loading -> item(key = "loading") {
                SiNoteText(stringResource(R.string.si_history_loading), isError = false)
            }
            state == SiHistoryState.ReadError -> {
                item(key = "read-error") { SiNoteText(stringResource(R.string.si_history_read_error), true) }
                item(key = "retry") {
                    KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = vm::reload) {
                        Text(stringResource(R.string.si_retry))
                    }
                }
            }
            chat != null -> historyDetail(chat)
            chats != null -> {
                if (vm.artistOnly) item(key = "scope") {
                    SiNoteText(stringResource(R.string.si_history_artist_scope), false)
                }
                if (chats.isEmpty()) item(key = "empty") {
                    Text(stringResource(R.string.si_history_empty), style = MaterialTheme.typography.labelMedium)
                }
                chats.forEach { saved ->
                    item(key = saved.id.toString()) { HistoryCard(saved) { openChat(saved.id) } }
                }
                item(key = "privacy") {
                    Text(
                        stringResource(R.string.si_history_info, SiChatHistoryStore.MAX_TURNS),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (deleteError) item(key = "delete-error") {
            SiNoteText(stringResource(R.string.si_history_delete_error), true)
        }
        val canReset = chatId == null && !vm.artistOnly && state == SiHistoryState.ReadError
        if (!chats.isNullOrEmpty() || canReset) item(key = "delete") {
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = { confirming = true }) {
                Text(
                    stringResource(if (chat != null) R.string.si_history_delete else R.string.si_history_clear),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item(key = "back") {
            SettingsBackButton(
                stringResource(if (chatId == null) R.string.si_history_back else R.string.si_history_back_list),
                back,
            )
        }
    }
    AlertDialog(
        visible = confirming,
        onDismissRequest = { confirming = false },
        title = {
            Text(stringResource(when {
                chatId != null -> R.string.si_history_delete_title
                vm.artistOnly -> R.string.si_history_clear_artist_title
                else -> R.string.si_history_clear_title
            }))
        },
        text = { Text(stringResource(R.string.si_history_delete_body)) },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = { confirming = false }) {
                Text(stringResource(R.string.si_cancel))
            }
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                confirming = false
                if (chatId == null) vm.clear() else chat?.let { vm.delete(it.id) }
            }) {
                Text(stringResource(if (chatId == null) R.string.si_history_clear_confirm else R.string.si_delete))
            }
        },
    )
}

@Composable
private fun HistoryCard(chat: SiHistoryChat, open: () -> Unit) {
    val first = chat.turns.first()
    KPopCard(modifier = Modifier.fillMaxWidth(), onClick = open) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    first.artistName ?: stringResource(R.string.si_ask_title),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(stringResource(R.string.si_history_turns, chat.turns.size),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(first.question, style = MaterialTheme.typography.labelMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            SiNoteText(historyDate(chat.turns.last().savedAt), false)
        }
    }
}

private fun ScalingLazyListScope.historyDetail(chat: SiHistoryChat) {
    item(key = "time") { SiNoteText(historyDate(chat.turns.last().savedAt), false) }
    chat.turns.forEachIndexed { index, turn ->
        item(key = "question-${turn.turnId}") {
            ChatQuestion(turn.question, MaterialTheme.typography.bodyMedium, separate = index > 0)
        }
        item(key = "reply-${turn.turnId}") {
            ChatReply(
                reply = SiAskUiState.Completed(turn.answer, turn.citations, turn.finishReason),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun historyDate(time: Long): String {
    val local = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    val pattern = if (local.year == LocalDate.now().year) "M月d日 HH:mm" else "yyyy/M/d HH:mm"
    return local.format(DateTimeFormatter.ofPattern(pattern))
}
