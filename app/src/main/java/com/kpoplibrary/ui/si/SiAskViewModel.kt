package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.LibraryRepository
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiContextBuilder
import com.kpoplibrary.si.SiConversation
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiPromptBuilder
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiRunOutcome
import com.kpoplibrary.si.SiRunSpec
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiTurn
import com.kpoplibrary.si.SiUsageStore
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
        val truncated: Boolean,
        val filtered: Boolean,
        val unfinished: Boolean,
    ) : SiAskUiState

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
    private val artistContextLoader: suspend (Long) -> String?,
) : AndroidViewModel(app) {
    constructor(app: Application, artistId: Long?) : this(
        app,
        artistId,
        SiRequestRunner(SiSettingsRepository(app), SiUsageStore(app)),
        SiSettingsRepository(app),
        { id -> loadArtistContext(app, id) },
    )

    private val _question = MutableStateFlow("")
    val question: StateFlow<String> = _question.asStateFlow()

    private val _state = MutableStateFlow<SiAskUiState>(SiAskUiState.Idle)
    val state: StateFlow<SiAskUiState> = _state.asStateFlow()

    private val _history = MutableStateFlow(SiAskHistory())
    val history: StateFlow<SiAskHistory> = _history.asStateFlow()

    private val _capabilities = MutableStateFlow(SiAskCapabilities())
    val capabilities: StateFlow<SiAskCapabilities> = _capabilities.asStateFlow()

    private val _providerChanged = MutableStateFlow(false)
    val providerChanged: StateFlow<Boolean> = _providerChanged.asStateFlow()

    private var job: Job? = null
    private var conversation: SiConversation? = null
    private var profileKey: String? = null

    init {
        observeSettings()
        viewModelScope.launch {
            val guide = runner.preflight(SiFeature.CHAT)
            if (guide != null) _state.value = guide.toAskState()
        }
    }

    fun updateQuestion(value: String) {
        _question.value = value.take(SiPromptBuilder.MAX_QUESTION_LENGTH)
    }

    /** 提交一次提问；携带当前会话的有界历史。 */
    fun submit() {
        val question = _question.value.trim()
        if (question.isBlank() || job?.isActive == true) return
        _providerChanged.value = false
        _state.value = SiAskUiState.Asking
        // 先保存任务再允许请求开始，回复可见时立即允许追问。
        val request = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val result = ask(question)
            ensureActive()
            job = null
            _state.value = result
        }
        job = request
        request.start()
    }

    fun retry() = submit()

    fun stop() {
        val active = job
        if (active?.isActive != true) return
        active.cancel()
        _state.value = SiAskUiState.Cancelled
    }

    fun newChat() {
        job?.cancel()
        conversation = null
        _history.value = SiAskHistory()
        _providerChanged.value = false
        _question.value = ""
        _state.value = SiAskUiState.Idle
    }

    fun dismissProviderNotice() {
        _providerChanged.value = false
    }

    fun cancel() {
        job?.cancel()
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
                val key = profile?.let { "${it.id}|${it.protocol}|${it.model}" }
                if (key == profileKey) return@collect
                val hadProfile = profileKey != null
                profileKey = key
                if (hadProfile) {
                    job?.cancel()
                    conversation = null
                    _history.value = SiAskHistory()
                    _providerChanged.value = true
                    _state.value = SiAskUiState.Idle
                }
                if (profile == null) {
                    conversation = null
                    _history.value = SiAskHistory()
                    _state.value = SiAskUiState.NoProfile
                } else {
                    val guide = runner.preflight(SiFeature.CHAT)
                    when {
                        guide != null -> _state.value = guide.toAskState()
                        _state.value is SiAskUiState.NoProfile ||
                            _state.value is SiAskUiState.NeedsRepair ->
                            _state.value = SiAskUiState.Idle
                    }
                }
            }
        }
    }

    private suspend fun ask(question: String): SiAskUiState {
        var artistContext: String? = null
        if (artistId != null) {
            artistContext = artistContextLoader(artistId)
            if (artistContext == null) {
                return SiAskUiState.Failed(
                    SiError(SiErrorCode.INVALID_REQUEST, "未找到艺人资料")
                )
            }
        }
        val prompts = SiPromptBuilder.chat(question, artistContext)
        val text = StringBuilder()
        val citations = LinkedHashMap<String, SiCitation>()
        val history = conversation?.turns.orEmpty()
        val outcome = runner.run(
            SiRunSpec(
                feature = SiFeature.CHAT,
                systemPrompt = prompts.first,
                userPrompt = prompts.second,
                enableSearch = _capabilities.value.searchSupported,
                maxOutputTokens = SiPromptBuilder.CHAT_MAX_OUTPUT_TOKENS,
                timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
                history = history,
            )
        ) { event ->
            when (event) {
                is SiEvent.Searching -> _state.value = SiAskUiState.Streaming(
                    text = text.toString(),
                    citations = citations.values.toList(),
                    searching = true,
                )

                is SiEvent.TextDelta -> {
                    text.append(event.text)
                    _state.value = SiAskUiState.Streaming(
                        text = text.toString(),
                        citations = citations.values.toList(),
                        searching = false,
                    )
                }

                is SiEvent.Citation -> {
                    citations.putIfAbsent(event.citation.url, event.citation)
                    _state.value = SiAskUiState.Streaming(
                        text = text.toString(),
                        citations = citations.values.toList(),
                        searching = false,
                    )
                }

                else -> Unit
            }
        }
        currentCoroutineContext().ensureActive()
        return when (outcome) {
            is SiRunOutcome.Completed -> {
                if (outcome.text.isNotBlank()) {
                    appendTurn(question, outcome)
                }
                SiAskUiState.Completed(
                    text = outcome.text,
                    citations = outcome.citations.distinctBy { it.url },
                    truncated = outcome.finishReason == SiFinishReason.LENGTH,
                    filtered = outcome.finishReason == SiFinishReason.CONTENT_FILTER,
                    unfinished = outcome.finishReason == SiFinishReason.UNKNOWN,
                )
            }

            is SiRunOutcome.Failed -> {
                if (outcome.error.code == SiErrorCode.INVALID_REQUEST && history.isNotEmpty()) {
                    conversation = null
                    _history.value = SiAskHistory()
                    SiAskUiState.Failed(
                        SiError(SiErrorCode.INVALID_REQUEST, "上下文已失效，请重试", outcome.error)
                    )
                } else {
                    outcome.error.toAskState()
                }
            }
        }
    }

    private fun appendTurn(question: String, outcome: SiRunOutcome.Completed) {
        val turn = SiTurn(
            question = question,
            answer = outcome.text,
            citations = outcome.citations.distinctBy { it.url },
            nativeState = outcome.nativeState,
        )
        val current = conversation
        conversation = if (
            current != null &&
            current.profileId == outcome.profileId &&
            current.protocol == outcome.protocol &&
            current.model == outcome.model
        ) {
            current.withTurn(turn)
        } else {
            SiConversation(
                profileId = outcome.profileId,
                protocol = outcome.protocol,
                model = outcome.model,
                turns = listOf(turn),
            )
        }
        val updated = conversation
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
        suspend fun loadArtistContext(app: Application, artistId: Long): String? {
            val repository = LibraryRepository(LibraryDatabase.get(app).libraryDao())
            val artist = repository.artist(artistId).first() ?: return null
            val group = artist.groupId?.let { repository.group(it).first() }
            val company = repository.company(artist.companyId).first()
            val aliases = repository.artistAliases(artistId).first()
            return SiContextBuilder.artistContext(artist, group, company, aliases)
        }
    }
}
