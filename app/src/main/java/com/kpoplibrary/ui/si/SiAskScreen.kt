package com.kpoplibrary.ui.si

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.WearList
import com.kpoplibrary.ui.WearTextField

@Composable
fun SiAskScreen(vm: SiAskViewModel, openSiSettings: () -> Unit, openHistory: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val capabilities by vm.capabilities.collectAsStateWithLifecycle()
    val providerChanged by vm.providerChanged.collectAsStateWithLifecycle()
    DisposableEffect(vm) {
        onDispose { vm.cancel() }
    }

    val needsSettings = state is SiAskUiState.NoProfile || state is SiAskUiState.NeedsRepair
    if (vm.isGlobal && !needsSettings) {
        SiChatScreen(vm, state, providerChanged, capabilities.searchSupported, openSiSettings, openHistory)
        return
    }

    val question by vm.question.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val searchEnabled by vm.searchEnabled.collectAsStateWithLifecycle()
    val busy = state is SiAskUiState.Asking || state is SiAskUiState.Streaming
    val keyboard = LocalSoftwareKeyboardController.current
    WearList {
        item(key = "si-ask-header") {
            ListHeader { Text(stringResource(R.string.si_ask_title)) }
        }
        if (providerChanged) {
            item(key = "si-ask-provider-changed") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.si_ask_provider_changed))
                        KPopCardButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = vm::dismissProviderNotice,
                        ) {
                            Text(stringResource(R.string.si_ask_dismiss))
                        }
                    }
                }
            }
        }
        if (!vm.isGlobal && history.turns > 0) {
            item(key = "si-ask-history") {
                SiHistoryCard(history)
            }
        }
        if (!vm.isGlobal) item(key = "si-ask-field") {
            WearTextField(
                value = question,
                onValueChange = vm::updateQuestion,
                placeholder = stringResource(R.string.si_ask_placeholder),
                // 手表输入法的「完成」只收起键盘，点「提问」才发送草稿。
                imeAction = ImeAction.Done,
            )
        }
        if (!needsSettings) {
            if (capabilities.searchSupported) {
                item(key = "si-ask-search-mode") {
                    val mode = stringResource(if (searchEnabled) R.string.si_search_on else R.string.si_search_off)
                    KPopCardButton(
                        modifier = Modifier.fillMaxWidth().semantics { stateDescription = mode },
                        enabled = !busy,
                        onClick = vm::toggleSearch,
                    ) {
                        Text(stringResource(R.string.si_search_mode, mode))
                    }
                }
            }
            item(key = "si-ask-submit") {
                KPopCardButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = question.isNotBlank() && !busy,
                    onClick = {
                        keyboard?.hide()
                        vm.submit()
                    },
                ) {
                    Text(stringResource(R.string.si_ask_submit))
                }
            }
        }
        if (!capabilities.searchSupported && !needsSettings) {
            item(key = "si-ask-no-search") {
                SiNoteText(stringResource(R.string.si_ask_no_search), isError = false)
            }
        }
        when (val current = state) {
            SiAskUiState.Idle -> Unit

            SiAskUiState.Asking -> {
                item(key = "si-ask-waiting") {
                    SiAnswerCard(text = "", statusText = stringResource(R.string.si_ask_waiting))
                }
                item(key = "si-ask-stop") { SiStopButton(vm::stop) }
            }

            is SiAskUiState.Streaming -> {
                item(key = "si-ask-answer") {
                    SiAnswerCard(
                        text = current.text,
                        statusText = if (current.searching) stringResource(R.string.si_ask_searching) else null,
                    )
                }
                if (current.citations.isNotEmpty()) {
                    item(key = "si-ask-sources") { SiSourcesCard(current.citations) }
                }
                item(key = "si-ask-stop") { SiStopButton(vm::stop) }
            }

            is SiAskUiState.Completed -> {
                item(key = "si-ask-answer") { SiAnswerCard(text = current.text) }
                if (current.filtered) {
                    item(key = "si-ask-filtered") {
                        SiNoteText(stringResource(R.string.si_ask_filtered), isError = true)
                    }
                } else if (current.truncated) {
                    item(key = "si-ask-truncated") {
                        SiNoteText(stringResource(R.string.si_ask_truncated), isError = false)
                    }
                } else if (current.unfinished) {
                    item(key = "si-ask-unfinished") {
                        SiNoteText(stringResource(R.string.si_ask_unfinished), isError = false)
                    }
                }
                if (current.citations.isNotEmpty()) {
                    item(key = "si-ask-sources") { SiSourcesCard(current.citations) }
                }
                if (current.historySaveFailed) {
                    item(key = "si-ask-save-error") {
                        SiNoteText(stringResource(R.string.si_history_save_error), isError = true)
                    }
                }
                item(key = "si-ask-actions") { SiAskActions(vm::retry, vm::newChat) }
            }

            is SiAskUiState.Failed -> {
                item(key = "si-ask-error") {
                    KPopCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            current.error.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                item(key = "si-ask-actions") { SiAskActions(vm::retry, vm::newChat) }
            }

            SiAskUiState.Cancelled -> {
                item(key = "si-ask-cancelled") {
                    SiNoteText(stringResource(R.string.si_ask_cancelled), isError = false)
                }
                item(key = "si-ask-actions") { SiAskActions(vm::retry, vm::newChat) }
            }

            SiAskUiState.NoProfile -> item(key = "si-ask-no-profile") {
                SiGuideCard(
                    title = stringResource(R.string.si_settings_empty_title),
                    body = stringResource(R.string.si_no_profile_body),
                    onOpenSettings = openSiSettings,
                )
            }

            SiAskUiState.NeedsRepair -> item(key = "si-ask-needs-repair") {
                SiGuideCard(
                    title = stringResource(R.string.si_needs_repair),
                    body = stringResource(R.string.si_needs_repair_body),
                    onOpenSettings = openSiSettings,
                )
            }
        }
        if (state !is SiAskUiState.Asking && state !is SiAskUiState.Streaming) {
            item(key = "si-ask-open-history") {
                KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = openHistory) {
                    Text(stringResource(R.string.si_history_title))
                }
            }
        }
    }
}

@Composable
private fun SiHistoryCard(history: SiAskHistory) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(R.string.si_ask_history_turns, history.turns),
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                stringResource(R.string.si_ask_history_recent),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            history.recentQuestions.forEach { question ->
                Text(
                    text = "· $question",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SiAnswerCard(text: String, statusText: String? = null) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            statusText?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (text.isNotBlank()) Text(text)
        }
    }
}

@Composable
internal fun SiNoteText(text: String, isError: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SiStopButton(onStop: () -> Unit) {
    KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onStop) {
        Text(stringResource(R.string.si_stop))
    }
}

@Composable
private fun SiAskActions(onRetry: () -> Unit, onNewChat: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        KPopCardButton(modifier = Modifier.weight(1f), onClick = onRetry) {
            Text(stringResource(R.string.si_retry))
        }
        KPopCardButton(modifier = Modifier.weight(1f), onClick = onNewChat) {
            Text(stringResource(R.string.si_ask_new_chat))
        }
    }
}
