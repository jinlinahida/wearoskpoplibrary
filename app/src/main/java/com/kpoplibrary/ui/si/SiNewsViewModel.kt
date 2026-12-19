package com.kpoplibrary.ui.si

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiNewsAudience
import com.kpoplibrary.si.SiNewsCacheStore
import com.kpoplibrary.si.SiNewsDigest
import com.kpoplibrary.si.SiNewsRefresh
import com.kpoplibrary.si.SiNewsRefreshDiagnostics
import com.kpoplibrary.si.SiNewsFeedResult
import com.kpoplibrary.si.SiNewsStage
import com.kpoplibrary.si.SiNewsWindow
import com.kpoplibrary.si.SiProfile
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.isOfficialDeepSeek
import com.kpoplibrary.si.matches
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal sealed interface SiNewsUiState {
    data object Loading : SiNewsUiState
    data object Empty : SiNewsUiState
    data class Ready(val digest: SiNewsDigest, val fromCache: Boolean) : SiNewsUiState
    data class Refreshing(val stage: SiNewsStage) : SiNewsUiState
    data class Error(val error: SiError, val retained: SiNewsDigest? = null) : SiNewsUiState
    data object NoProfile : SiNewsUiState
    data object NeedsRepair : SiNewsUiState
    data object SearchUnsupported : SiNewsUiState
}

internal fun SiNewsUiState.digestOrNull(): SiNewsDigest? = when (this) {
    is SiNewsUiState.Ready -> digest
    is SiNewsUiState.Error -> retained
    else -> null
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
    private val groupType: StateFlow<String?> = MutableStateFlow(null),
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val audienceFor: suspend (String) -> SiNewsAudience = {
        SiNewsAudience.load(LibraryDatabase.get(app).libraryDao(), it)
    },
) : AndroidViewModel(app) {
    constructor(app: Application, groupType: StateFlow<String?>) : this(
        app, SiRequestRunner(SiSettingsRepository(app), SiUsageStore(app)), SiNewsCacheStore(app), groupType,
    )

    private val _state = MutableStateFlow<SiNewsUiState>(SiNewsUiState.Loading)
    internal val state = _state.asStateFlow()
    private var profile: SiProfile? = null
    private var filter: String? = null
    private var localZone = zone()
    private var audience = SiNewsAudience(null)
    private var generation = 0L
    private var loadJob: Job? = null
    private var refreshJob: Job? = null
    private var expiryJob: Job? = null
    private var beforeRefresh: SiNewsUiState = SiNewsUiState.Empty
    private var refreshWindow: SiNewsWindow? = null

    internal val official: Boolean get() = profile?.isOfficialDeepSeek() == true
    internal val currentFilter: String? get() = filter
    private fun window() = SiNewsWindow(now(), zone())

    init {
        viewModelScope.launch {
            combine(runner.activeProfiles, groupType) { active, scope -> active to scope }
                .catch {
                    invalidate()
                    _state.value = SiNewsUiState.NeedsRepair
                }.collect { (active, scope) -> load(active, scope) }
        }
    }

    private fun invalidate() {
        generation++
        loadJob?.cancel()
        refreshJob?.cancel()
        expiryJob?.cancel()
        refreshWindow = null
        beforeRefresh = SiNewsUiState.Empty
        _state.value = SiNewsUiState.Loading
    }

    private fun load(active: SiProfile?, scope: String?) {
        invalidate()
        profile = active
        filter = scope
        localZone = zone()
        if (active == null) {
            _state.value = SiNewsUiState.NoProfile
            return
        }
        val request = generation
        loadJob = viewModelScope.launch {
            try {
                val guide = runner.preflight(SiFeature.NEWS)
                if (!current(request)) return@launch
                if (guide != null) {
                    _state.value = if (guide.code == SiErrorCode.INVALID_REQUEST) SiNewsUiState.NeedsRepair
                        else guide.toNewsState()
                    return@launch
                }
                if (!SiProviderPresets.find(active.providerId).supportsSearch) {
                    _state.value = SiNewsUiState.SearchUnsupported
                    return@launch
                }
                val localAudience = if (scope == null) SiNewsAudience(null) else audienceFor(scope)
                val loaded = try {
                    cacheStore.loadToday(window())?.takeIf { it.matches(active, scope) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                val cached = loaded?.copy(items = loaded.items.filter {
                    localAudience.accepts(it.subjects, "${it.title} ${it.latest.text}")
                })
                if (current(request)) {
                    audience = localAudience
                    show(cached?.let { SiNewsUiState.Ready(it, fromCache = true) } ?: SiNewsUiState.Empty)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current(request)) _state.value = SiNewsUiState.Error(SiError(SiErrorCode.UNKNOWN, "无法核对团体筛选"))
            }
        }
    }

    private fun current(request: Long) =
        generation == request && filter == groupType.value && localZone == zone()

    fun refresh() {
        val active = profile ?: return
        if (_state.value !is SiNewsUiState.Ready && _state.value !is SiNewsUiState.Error &&
            _state.value != SiNewsUiState.Empty) return
        if (!current(generation) || audience.groupType != filter) {
            load(active, groupType.value)
            return
        }
        val start = window()
        val request = ++generation
        expiryJob?.cancel()
        beforeRefresh = _state.value
        val previous = beforeRefresh.digestOrNull()?.current(start)
        refreshWindow = start
        _state.value = SiNewsUiState.Refreshing(SiNewsStage.SEARCHING)
        refreshJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val diagnostics = SiNewsRefreshDiagnostics()
            try {
                val result = SiNewsRefresh(runner).run(active, audience, start, previous, diagnostics) { stage ->
                    if (current(request)) _state.value = SiNewsUiState.Refreshing(stage)
                }
                if (!current(request) || !runner.isActive(active)) {
                    diagnostics.outcome = "SUPERSEDED"
                    return@launch
                }
                val digest = result.current(window())
                if (digest == null) {
                    diagnostics.outcome = "EXPIRED"
                    show(SiNewsUiState.Empty)
                    return@launch
                }
                try {
                    val saved = cacheStore.save(digest) { current(request) && window().today == start.today }
                    diagnostics.cache = if (saved) "SAVED" else "SKIPPED"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    diagnostics.cache = "FAILED"
                }
                if (current(request)) {
                    show(SiNewsUiState.Ready(digest, fromCache = false))
                    val visible = _state.value.digestOrNull()
                    diagnostics.outcome = if (visible == null) "EXPIRED" else "COMPLETED"
                    diagnostics.feeds.forEach { (feed, counts) ->
                        val size = visible?.items?.count { feed in it.feeds } ?: 0
                        val fresh = visible?.groups?.get(feed)?.result == SiNewsFeedResult.UPDATED
                        counts.fresh = if (fresh) size else 0
                        counts.retained = if (fresh) 0 else size
                    }
                } else diagnostics.outcome = "SUPERSEDED"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SiError) {
                diagnostics.outcome = error.code.name
                if (current(request)) show(error.toNewsState(previous))
            } catch (_: Exception) {
                diagnostics.outcome = SiErrorCode.UNKNOWN.name
                if (current(request)) show(SiNewsUiState.Error(SiError(SiErrorCode.UNKNOWN, "刷新失败，请重试"), previous))
            } finally {
                if (current(request) && _state.value is SiNewsUiState.Error) {
                    val retained = _state.value.digestOrNull()
                    diagnostics.feeds.forEach { (feed, counts) ->
                        counts.fresh = 0
                        counts.retained = retained?.items?.count { feed in it.feeds } ?: 0
                    }
                }
                diagnostics.log()
                if (request == generation && localZone != zone()) load(active, groupType.value)
            }
        }
        refreshJob?.start()
    }

    fun cancel() {
        if (_state.value !is SiNewsUiState.Refreshing) return
        generation++
        refreshJob?.cancel()
        show(beforeRefresh)
    }

    /** Called on resume, time/zone changes, opening a detail and at the next expiry. */
    fun revalidate() {
        if (filter != groupType.value || localZone != zone()) {
            load(profile, groupType.value)
            return
        }
        val current = _state.value
        if (current is SiNewsUiState.Refreshing) {
            if (refreshWindow?.today != window().today) cancel()
        } else if (current.digestOrNull() != null) show(current)
    }

    private fun show(next: SiNewsUiState) {
        expiryJob?.cancel()
        val currentWindow = window()
        val digest = next.digestOrNull()?.current(currentWindow)
        _state.value = when (next) {
            is SiNewsUiState.Ready -> digest?.let { next.copy(digest = it) } ?: SiNewsUiState.Empty
            is SiNewsUiState.Error -> next.copy(retained = digest)
            else -> next
        }
        if (digest != null) {
            expiryJob = viewModelScope.launch {
                delay(Duration.between(currentWindow.now, digest.nextExpiry()).toMillis().coerceAtLeast(1))
                revalidate()
            }
        }
    }

    private fun SiError.toNewsState(retained: SiNewsDigest? = null): SiNewsUiState = when (guideStateOrNull()) {
        SiGuideState.NO_PROFILE -> SiNewsUiState.NoProfile
        SiGuideState.NEEDS_REPAIR -> SiNewsUiState.NeedsRepair
        null -> if (code == SiErrorCode.UNSUPPORTED_PROVIDER) SiNewsUiState.SearchUnsupported
            else SiNewsUiState.Error(this, retained)
    }
}
