package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiNewsCacheStore
import com.kpoplibrary.si.SiNewsDigest
import com.kpoplibrary.si.SiNewsParser
import com.kpoplibrary.si.SiPromptBuilder
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiRunOutcome
import com.kpoplibrary.si.SiRunSpec
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsageStore
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SiNewsUiState {
    data object Loading : SiNewsUiState
    data object Empty : SiNewsUiState
    data class Ready(val digest: SiNewsDigest, val fromCache: Boolean) : SiNewsUiState
    data object Refreshing : SiNewsUiState
    data class Error(val error: SiError) : SiNewsUiState
    data object NoProfile : SiNewsUiState
    data object NeedsRepair : SiNewsUiState
    data object SearchUnsupported : SiNewsUiState
}

internal enum class SiGuideState { NO_PROFILE, NEEDS_REPAIR }

internal fun SiError.guideStateOrNull(): SiGuideState? = when (code) {
    SiErrorCode.NO_ACTIVE_PROFILE -> SiGuideState.NO_PROFILE
    SiErrorCode.SECURE_STORAGE -> SiGuideState.NEEDS_REPAIR
    else -> null
}

class SiNewsViewModel internal constructor(
    app: Application,
    private val runner: SiRequestRunner,
    private val cacheStore: SiNewsCacheStore,
) : AndroidViewModel(app) {
    constructor(app: Application) : this(
        app,
        SiRequestRunner(SiSettingsRepository(app), SiUsageStore(app)),
        SiNewsCacheStore(app),
    )

    private val _state = MutableStateFlow<SiNewsUiState>(SiNewsUiState.Loading)
    val state: StateFlow<SiNewsUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        load()
    }

    /** 手动刷新：只有用户点击才会发请求，缓存命中时不调用。 */
    fun refresh() {
        if (job?.isActive == true) return
        if (_state.value is SiNewsUiState.SearchUnsupported) return
        _state.value = SiNewsUiState.Refreshing
        job = viewModelScope.launch { requestDigest() }
    }

    fun cancel() {
        job?.cancel()
    }

    private fun load() {
        job?.cancel()
        job = viewModelScope.launch {
            val guide = runner.preflight(SiFeature.NEWS)
            if (guide != null) {
                _state.value = guide.toNewsState()
                return@launch
            }
            if (!runner.supportsSearch()) {
                _state.value = SiNewsUiState.SearchUnsupported
                return@launch
            }
            val cached = loadTodayQuietly()
            _state.value = if (cached == null) {
                SiNewsUiState.Empty
            } else {
                SiNewsUiState.Ready(cached, fromCache = true)
            }
        }
    }

    private suspend fun requestDigest() {
        val prompts = SiPromptBuilder.news()
        val outcome = runner.run(
            SiRunSpec(
                feature = SiFeature.NEWS,
                systemPrompt = prompts.first,
                userPrompt = prompts.second,
                enableSearch = true,
                maxOutputTokens = SiPromptBuilder.NEWS_MAX_OUTPUT_TOKENS,
                timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
            )
        )
        _state.value = when (outcome) {
            is SiRunOutcome.Completed -> {
                val digest = SiNewsDigest(
                    generatedAt = System.currentTimeMillis(),
                    dateKey = LocalDate.now().toString(),
                    items = SiNewsParser.parse(outcome.text),
                    rawText = outcome.text,
                    citations = outcome.citations.distinctBy { it.url },
                    providerId = outcome.providerId,
                    model = outcome.model,
                )
                saveQuietly(digest)
                SiNewsUiState.Ready(digest, fromCache = false)
            }

            is SiRunOutcome.Failed -> outcome.error.toNewsState()
        }
    }

    private suspend fun loadTodayQuietly(): SiNewsDigest? = try {
        cacheStore.loadToday()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private suspend fun saveQuietly(digest: SiNewsDigest) {
        try {
            cacheStore.save(digest)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // 缓存写入失败不影响本次展示
        }
    }

    private fun SiError.toNewsState(): SiNewsUiState = when (guideStateOrNull()) {
        SiGuideState.NO_PROFILE -> SiNewsUiState.NoProfile
        SiGuideState.NEEDS_REPAIR -> SiNewsUiState.NeedsRepair
        null -> SiNewsUiState.Error(this)
    }
}
