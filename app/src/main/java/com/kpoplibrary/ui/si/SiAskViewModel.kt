package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.LibraryRepository
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiContextBuilder
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiPromptBuilder
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiRunOutcome
import com.kpoplibrary.si.SiRunSpec
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsageStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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
    private val artistContextLoader: suspend (Long) -> String?,
) : AndroidViewModel(app) {
    constructor(app: Application, artistId: Long?) : this(
        app,
        artistId,
        SiRequestRunner(SiSettingsRepository(app), SiUsageStore(app)),
        { id -> loadArtistContext(app, id) },
    )

    private val _question = MutableStateFlow("")
    val question: StateFlow<String> = _question.asStateFlow()

    private val _state = MutableStateFlow<SiAskUiState>(SiAskUiState.Idle)
    val state: StateFlow<SiAskUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            val guide = runner.preflight(SiFeature.CHAT)
            if (guide != null) _state.value = guide.toAskState()
        }
    }

    fun updateQuestion(value: String) {
        _question.value = value.take(SiPromptBuilder.MAX_QUESTION_LENGTH)
    }

    /** 单轮提问：每次提交都是独立请求，不携带上一轮内容。 */
    fun submit() {
        val question = _question.value.trim()
        if (question.isBlank() || job?.isActive == true) return
        _state.value = SiAskUiState.Asking
        job = viewModelScope.launch { ask(question) }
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
        _question.value = ""
        _state.value = SiAskUiState.Idle
    }

    fun cancel() {
        job?.cancel()
    }

    private suspend fun ask(question: String) {
        var artistContext: String? = null
        if (artistId != null) {
            artistContext = artistContextLoader(artistId)
            if (artistContext == null) {
                _state.value = SiAskUiState.Failed(
                    SiError(SiErrorCode.INVALID_REQUEST, "未找到艺人资料")
                )
                return
            }
        }
        val prompts = SiPromptBuilder.chat(question, artistContext)
        val text = StringBuilder()
        val citations = LinkedHashMap<String, SiCitation>()
        val outcome = runner.run(
            SiRunSpec(
                feature = SiFeature.CHAT,
                systemPrompt = prompts.first,
                userPrompt = prompts.second,
                enableSearch = true,
                maxOutputTokens = SiPromptBuilder.CHAT_MAX_OUTPUT_TOKENS,
                timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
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
        _state.value = when (outcome) {
            is SiRunOutcome.Completed -> SiAskUiState.Completed(
                text = outcome.text,
                citations = outcome.citations.distinctBy { it.url },
                truncated = outcome.finishReason == SiFinishReason.LENGTH,
                filtered = outcome.finishReason == SiFinishReason.CONTENT_FILTER,
            )

            is SiRunOutcome.Failed -> outcome.error.toAskState()
        }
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
