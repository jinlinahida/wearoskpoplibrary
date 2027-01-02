package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kpoplibrary.R
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.LibraryRepository
import com.kpoplibrary.si.SiChatHistoryStore
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiContextBuilder
import com.kpoplibrary.si.SiConversation
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiHistoryTurn
import com.kpoplibrary.si.SiProfile
import com.kpoplibrary.si.SiPromptBuilder
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiRunOutcome
import com.kpoplibrary.si.SiRunSpec
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiTurn
import com.kpoplibrary.si.SiUsageStore
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class SiAskHistory(
    val turns: Int = 0,
    val recentQuestions: List<String> = emptyList(),
)

data class SiAskCapabilities(
    val searchSupported: Boolean = true,
    val providerName: String? = null,
)

internal class SiAskArtist(val name: String, val context: String)

/** 只记录已发送的问题和最终显示的答复。流式增量由 state 提供，不在这里存服务商原生状态。 */
internal data class SiChatTurn(
    val id: Long,
    val question: String,
    val reply: SiAskUiState = SiAskUiState.Asking,
    val interrupted: SiAskUiState.Streaming? = null,
)

sealed interface SiAskUiState {
    data object Idle : SiAskUiState
    data object Asking : SiAskUiState
    data class Streaming(
        val text: String,
        val citations: List<SiCitation>,
        val searching: Boolean,
    ) : SiAskUiState

    data class Completed(
        val text: String,
        val citations: List<SiCitation>,
        val finishReason: SiFinishReason,
        val historySaveFailed: Boolean = false,
    ) : SiAskUiState {
        val truncated get() = finishReason == SiFinishReason.LENGTH
        val filtered get() = finishReason == SiFinishReason.CONTENT_FILTER
        val unfinished get() = finishReason == SiFinishReason.UNKNOWN
    }

    data class Failed(val error: SiError) : SiAskUiState
    data object Cancelled : SiAskUiState
    data object NoProfile : SiAskUiState
    data object NeedsRepair : SiAskUiState
}

class SiAskViewModel internal constructor(
    app: Application,
    private val artistId: Long?,
    private val runner: SiRequestRunner,
    private val settings: SiSettingsRepository = SiSettingsRepository(app),
    private val historyStore: SiChatHistoryStore = SiChatHistoryStore(app),
    private val artistContextLoader: suspend (Long) -> SiAskArtist?,
) : AndroidViewModel(app) {
    constructor(app: Application, artistId: Long?) : this(
        app,
        artistId,
        SiRequestRunner(SiSettingsRepository(app), SiUsageStore(app)),
        artistContextLoader = { id -> loadArtistContext(app, id) },
    )

    private val _question = MutableStateFlow("")
    val question: StateFlow<String> = _question.asStateFlow()

    private val _searchEnabled = MutableStateFlow(false)
    internal val searchEnabled: StateFlow<Boolean> = _searchEnabled.asStateFlow()

    private val _state = MutableStateFlow<SiAskUiState>(SiAskUiState.Idle)
    val state: StateFlow<SiAskUiState> = _state.asStateFlow()

    internal val isGlobal = artistId == null
    private val _chatTurns = MutableStateFlow<List<SiChatTurn>>(emptyList())
    internal val chatTurns = _chatTurns.asStateFlow()

    private val _history = MutableStateFlow(SiAskHistory())
    val history: StateFlow<SiAskHistory> = _history.asStateFlow()

    private val _capabilities = MutableStateFlow(SiAskCapabilities())
    val capabilities: StateFlow<SiAskCapabilities> = _capabilities.asStateFlow()

    private val _providerChanged = MutableStateFlow(false)
    val providerChanged: StateFlow<Boolean> = _providerChanged.asStateFlow()

    private var job: Job? = null
    private var conversation: SiConversation? = null
    private var beforeLastQuestion: SiConversation? = null
    private var lastQuestion: String? = null
    private var lastSearchEnabled = false
    private var chatId = UUID.randomUUID()
    // 重试会创建新的气泡，但沿用同一条历史记录。
    private var historyTurnId = 0L
    private var nextTurnId = 0L
    private var activeProfile: SiProfile? = null

    init {
        observeSettings()
    }

    fun updateQuestion(value: String) {
        _question.value = value.take(SiPromptBuilder.MAX_QUESTION_LENGTH)
    }

    internal fun toggleSearch() {
        if (_capabilities.value.searchSupported) _searchEnabled.value = !_searchEnabled.value
    }

    /** 提交一次提问；携带当前会话的有界历史。 */
    fun submit() {
        val question = _question.value.trim()
        if (question.isBlank() || !canSend()) return
        beforeLastQuestion = conversation
        lastQuestion = question
        lastSearchEnabled = _searchEnabled.value && _capabilities.value.searchSupported
        _searchEnabled.value = false
        historyTurnId++
        if (isGlobal) {
            _question.value = ""
            _chatTurns.value += SiChatTurn(++nextTurnId, question)
        }
        send(question, lastSearchEnabled)
    }

    fun retry() {
        val question = lastQuestion ?: return
        if (!isGlobal && _question.value.trim() != question) return submit()
        if (!canSend()) return
        // 重新生成使用原请求发出前的上下文，即使上次回答挤掉了最早一轮也能复原。
        setConversation(beforeLastQuestion)
        if (isGlobal) {
            _chatTurns.value = _chatTurns.value.dropLast(1) + SiChatTurn(++nextTurnId, question)
        }
        send(question, lastSearchEnabled)
    }

    private fun canSend() = job?.isActive != true &&
        _state.value !is SiAskUiState.NoProfile && _state.value !is SiAskUiState.NeedsRepair

    private fun send(question: String, enableSearch: Boolean) {
        _providerChanged.value = false
        _state.value = SiAskUiState.Asking
        // 先保存任务再允许请求开始，回复可见时立即允许追问。
        val request = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val result = ask(question, enableSearch)
            ensureActive()
            job = null
            finishReply(result)
        }
        job = request
        request.start()
    }

    private fun finishReply(reply: SiAskUiState) {
        val turns = _chatTurns.value
        val last = turns.lastOrNull()
        if (last != null) {
            val interrupted = if (reply is SiAskUiState.Failed || reply is SiAskUiState.Cancelled) {
                _state.value as? SiAskUiState.Streaming
            } else null
            _chatTurns.value = turns.dropLast(1) + last.copy(reply = reply, interrupted = interrupted)
        }
        _state.value = reply
    }

    fun stop() {
        val active = job
        if (active?.isActive != true) return
        active.cancel()
        job = null
        finishReply(SiAskUiState.Cancelled)
    }

    fun newChat() = resetChat(clearDraft = true)

    private fun resetChat(clearDraft: Boolean) {
        job?.cancel()
        job = null
        setConversation(null)
        beforeLastQuestion = null
        lastQuestion = null
        lastSearchEnabled = false
        _searchEnabled.value = false
        chatId = UUID.randomUUID()
        historyTurnId = 0L
        _chatTurns.value = emptyList()
        _providerChanged.value = false
        if (clearDraft) _question.value = ""
        _state.value = SiAskUiState.Idle
    }

    fun dismissProviderNotice() {
        _providerChanged.value = false
    }

    fun cancel() {
        if (isGlobal) stop() else job?.cancel()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settings.settings.collect { current ->
                val profile = current.profiles.firstOrNull { it.id == current.activeProfileId }
                val preset = profile?.let { SiProviderPresets.find(it.providerId) }
                _capabilities.value = SiAskCapabilities(
                    searchSupported = preset?.supportsSearch ?: true,
                    providerName = preset?.displayName,
                )
                if (profile != null && profile == activeProfile) return@collect
                val hadProfile = activeProfile != null
                activeProfile = profile
                if (hadProfile) {
                    resetChat(clearDraft = isGlobal)
                    _providerChanged.value = true
                }
                if (profile == null) {
                    _state.value = SiAskUiState.NoProfile
                } else {
                    val guide = runner.preflight(SiFeature.CHAT)
                    if (_state.value is SiAskUiState.Idle ||
                        _state.value is SiAskUiState.NoProfile ||
                        _state.value is SiAskUiState.NeedsRepair
                    ) {
                        _state.value = guide?.toAskState() ?: SiAskUiState.Idle
                    }
                }
            }
        }
    }

    private suspend fun ask(question: String, enableSearch: Boolean): SiAskUiState {
        val artist = artistId?.let { artistContextLoader(it) }
        if (artistId != null && artist == null) {
            return SiAskUiState.Failed(SiError(SiErrorCode.INVALID_REQUEST, "未找到艺人资料"))
        }
        val prompts = SiPromptBuilder.chat(question, artist?.context, enableSearch)
        val text = StringBuilder()
        val citations = LinkedHashMap<String, SiCitation>()
        val profile = activeProfile
        val history = if (profile == null) emptyList() else {
            val model = profile.model ?: SiProviderPresets.find(profile.providerId).defaultModel ?: "未知"
            conversation?.historyFor(profile, model, enableSearch).orEmpty()
        }
        val requestContext = currentCoroutineContext()
        val outcome = runner.run(
            SiRunSpec(
                feature = SiFeature.CHAT,
                systemPrompt = prompts.first,
                userPrompt = prompts.second,
                enableSearch = enableSearch,
                maxOutputTokens = SiPromptBuilder.CHAT_MAX_OUTPUT_TOKENS,
                timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
                history = history,
                expectedProfile = profile,
            )
        ) { event ->
            requestContext.ensureActive()
            when (event) {
                is SiEvent.Searching -> Unit
                is SiEvent.TextDelta -> text.append(event.text)
                is SiEvent.Citation -> citations.putIfAbsent(event.citation.url, event.citation)
                is SiEvent.Completed -> {
                    if (isGlobal && event.text.isBlank() && event.finishReason == SiFinishReason.STOP) {
                        throw SiError(
                            SiErrorCode.INVALID_RESPONSE,
                            getApplication<Application>().getString(R.string.si_chat_empty),
                        )
                    }
                    return@run
                }
                is SiEvent.Failed -> return@run
            }
            _state.value = SiAskUiState.Streaming(
                text = text.toString(),
                citations = citations.values.toList(),
                searching = event is SiEvent.Searching,
            )
        }
        currentCoroutineContext().ensureActive()
        return when (outcome) {
            is SiRunOutcome.Completed -> {
                val sources = outcome.citations.distinctBy { it.url }
                val saveFailed = try {
                    historyStore.save(
                        SiHistoryTurn(
                            chatId = chatId,
                            turnId = historyTurnId,
                            savedAt = System.currentTimeMillis(),
                            artistId = artistId,
                            artistName = artist?.name,
                            question = question,
                            answer = outcome.text,
                            finishReason = outcome.finishReason,
                            citations = sources,
                        )
                    )
                    false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // 保存失败不影响已收到的答复，也绝不降级为明文或重新请求。
                    true
                }
                currentCoroutineContext().ensureActive()
                if (outcome.text.isNotBlank() && (!isGlobal || outcome.finishReason != SiFinishReason.CONTENT_FILTER)) {
                    appendTurn(question, outcome, enableSearch)
                }
                SiAskUiState.Completed(
                    text = outcome.text,
                    citations = sources,
                    finishReason = outcome.finishReason,
                    historySaveFailed = saveFailed,
                )
            }

            is SiRunOutcome.Failed -> {
                if (outcome.error.code == SiErrorCode.INVALID_REQUEST && history.isNotEmpty()) {
                    setConversation(null)
                    beforeLastQuestion = null
                    SiAskUiState.Failed(
                        SiError(SiErrorCode.INVALID_REQUEST, "上下文已失效，请重试", outcome.error)
                    )
                } else {
                    outcome.error.toAskState()
                }
            }
        }
    }

    private fun appendTurn(question: String, outcome: SiRunOutcome.Completed, enableSearch: Boolean) {
        val turn = SiTurn(
            question = question,
            answer = outcome.text,
            citations = outcome.citations.distinctBy { it.url },
            nativeState = outcome.nativeState,
            searchEnabled = enableSearch,
        )
        val current = conversation
        val base = if (
            current != null &&
            current.profileId == outcome.profileId &&
            current.protocol == outcome.protocol &&
            current.model == outcome.model
        ) {
            current
        } else {
            SiConversation(
                profileId = outcome.profileId,
                protocol = outcome.protocol,
                model = outcome.model,
            )
        }
        setConversation(base.withTurn(turn))
    }

    private fun setConversation(updated: SiConversation?) {
        conversation = updated
        _history.value = SiAskHistory(
            turns = updated?.turns?.size ?: 0,
            recentQuestions = updated?.recentQuestions().orEmpty(),
        )
    }

    private fun SiError.toAskState(): SiAskUiState = when (guideStateOrNull()) {
        SiGuideState.NO_PROFILE -> SiAskUiState.NoProfile
        SiGuideState.NEEDS_REPAIR -> SiAskUiState.NeedsRepair
        null -> SiAskUiState.Failed(this)
    }

    private companion object {
        suspend fun loadArtistContext(app: Application, artistId: Long): SiAskArtist? {
            val repository = LibraryRepository(LibraryDatabase.get(app).libraryDao())
            val artist = repository.artist(artistId).first() ?: return null
            val group = artist.groupId?.let { repository.group(it).first() }
            val company = repository.company(artist.companyId).first()
            val aliases = repository.artistAliases(artistId).first()
            return SiAskArtist(artist.name, SiContextBuilder.artistContext(artist, group, company, aliases))
        }
    }
}
