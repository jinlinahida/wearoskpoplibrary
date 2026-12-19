package com.kpoplibrary.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.kpoplibrary.data.DatabaseImportCounts
import com.kpoplibrary.KPopLibraryApp
import com.kpoplibrary.data.Artist
import com.kpoplibrary.data.Group
import com.kpoplibrary.data.ImageAssetManager
import com.kpoplibrary.data.identity
import com.kpoplibrary.data.DatabaseImportPreview
import com.kpoplibrary.data.DatabaseImportResult
import com.kpoplibrary.data.FavoriteTransferDecision
import com.kpoplibrary.data.DatabaseTransferManager
import com.kpoplibrary.data.counts
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.LibraryRepository
import com.kpoplibrary.data.BirthdayUiModel
import com.kpoplibrary.data.DebutUiModel
import com.kpoplibrary.data.ArtistSearchItem
import com.kpoplibrary.data.GroupSearchItem
import com.kpoplibrary.data.CompanySearchItem
import com.kpoplibrary.data.RandomTarget
import com.kpoplibrary.ui.home.HomeGreetingSession
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException

@OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val database = LibraryDatabase.get(app)
    private val repo = LibraryRepository(database.libraryDao())
    private val databaseTransfer = DatabaseTransferManager(app, database)
    private val filterStore = app.getSharedPreferences("display_settings", Context.MODE_PRIVATE)
    internal val homeGreeting = HomeGreetingSession(filterStore, repo::greetingNames)
    private fun readGroupType(): String? = when (filterStore.getString("filter", "全部")) {
        "仅女团" -> "GIRL"
        "仅男团" -> "BOY"
        else -> null
    }
    private val groupType = MutableStateFlow(readGroupType())
    private val _randomTarget = MutableStateFlow<RandomTarget?>(null)
    val contentGroupType = groupType.asStateFlow()
    fun artistVisible(id: Long) = groupType.flatMapLatest { type ->
        repo.visibleArtistIds(type).map { id in it }
    }
    fun groupVisible(id: Long) = groupType.flatMapLatest { type ->
        repo.visibleGroupIds(type).map { id in it }
    }
    private val filterListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "filter") {
            groupType.value = readGroupType()
            _randomTarget.value = null
        }
    }
    init { filterStore.registerOnSharedPreferenceChangeListener(filterListener) }
    override fun onCleared() {
        filterStore.unregisterOnSharedPreferenceChangeListener(filterListener)
        super.onCleared()
    }
    val query = MutableStateFlow("")
    val results = combine(query
        .debounce(250)
        .map { it.trim() }
        .distinctUntilChanged(), groupType) { text, type -> text to type }
        .flatMapLatest { (text, type) ->
            if (text.isBlank()) {
                flowOf(null)
            } else {
                flow<SearchUiState?> {
                    emit(null)
                    val streams = repo.search(text, type)
                    emitAll(combine(streams.artists, streams.groups, streams.companies) { artists, groups, companies ->
                        SearchUiState(artists, groups, companies)
                    })
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val databaseInfo = repo.databaseInfo().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    internal val daysMatterClock = DaysMatterClock()
    private val calendar = MutableStateFlow(DaysMatterCalendar(daysMatterClock.read().date))
    internal val daysMatterCalendar = calendar.asStateFlow()

    fun refreshDaysMatterDate(date: LocalDate) {
        calendar.update { it.updateToday(date) }
    }

    val monthEventDays = combine(calendar.map { it.month }.distinctUntilChanged(), groupType) { month, type -> month to type }
        .flatMapLatest { (month, type) ->
        repo.eventDaysInMonth(month.monthValue, type).map { days ->
            val visibleDays = days.filter { it in 1..month.lengthOfMonth() }.toSet()
            val eventDays = if (month.monthValue == 2 && month.lengthOfMonth() == 28 && 29 in days) {
                visibleDays + 28
            } else visibleDays
            month to eventDays
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun eventsFor(date: LocalDate) = groupType.flatMapLatest { type ->
        combine(repo.todayBirthdays(date, type), repo.todayDebuts(date, type)) { birthdays, debuts ->
            DaysMatterUiState(
                date = date,
                dateText = "${date.monthValue}月${date.dayOfMonth}日 · " +
                    listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")[date.dayOfWeek.value - 1],
                birthdays = birthdays,
                debuts = debuts,
                isLoaded = true
            )
        }
    }

    val daysMatterState = combine(
        calendar,
        calendar.map { it.selected }.distinctUntilChanged().flatMapLatest(::eventsFor)
    ) { selection, events ->
        val state = events.takeIf { it.date == selection.selected } ?: DaysMatterUiState()
        state.copy(isToday = selection.selected == selection.today)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DaysMatterUiState())

    fun selectDaysMatterDate(date: LocalDate) {
        calendar.update { it.updateToday(daysMatterClock.read().date).select(date) }
    }

    fun resetDaysMatterDateToToday() {
        calendar.value = DaysMatterCalendar(daysMatterClock.read().date)
    }

    fun setCalendarViewingMonth(ym: YearMonth) {
        calendar.update { it.copy(month = ym) }
    }

    fun previousCalendarMonth() {
        calendar.update { it.copy(month = it.month.minusMonths(1)) }
    }

    fun nextCalendarMonth() {
        calendar.update { it.copy(month = it.month.plusMonths(1)) }
    }

    val favoriteAlert = calendar.map { it.today }.distinctUntilChanged().flatMapLatest { date ->
        flow<FavoriteAlertInfo?> {
            emit(null)
            emitAll(eventsFor(date).map { events ->
                if (events.hasFavoriteEvents) FavoriteAlertInfo(
                    favoriteBirthdays = events.favoriteBirthdays,
                    favoriteDebuts = events.favoriteDebuts,
                    date = date
                ) else null
            })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismissFavoriteAlert(alert: FavoriteAlertInfo, prefs: AppPreferences) {
        val today = daysMatterClock.read().date
        refreshDaysMatterDate(today)
        if (alert.date == today) prefs.persistLastAnniversaryAlertDate(alert.date.toString())
    }

    fun artist(id: Long) = repo.artist(id)
    fun artistAliases(id: Long) = repo.artistAliases(id)
    fun timelineEvents(ownerType: String, ownerId: Long) = repo.timelineEvents(ownerType, ownerId)
    suspend fun artistImages(artist: Artist): List<String> = withContext(Dispatchers.IO) {
        ImageAssetManager.imagesFor(getApplication<Application>().assets, artist.identity(),
            database.libraryDao().allArtists().map { it.identity() })
    }
    fun tags() = repo.tags()
    fun tag(id: Long) = repo.tag(id)
    fun artistTags(id: Long) = repo.artistTags(id)
    fun artistsByTag(id: Long) = groupType.flatMapLatest { repo.artistsByTag(id, it) }
    fun group(id: Long) = repo.group(id)
    suspend fun groupImages(group: Group): List<String> = withContext(Dispatchers.IO) {
        ImageAssetManager.imagesFor(getApplication<Application>().assets, group.identity(),
            database.libraryDao().allGroups().map { it.identity() })
    }
    fun company(id: Long) = repo.company(id)
    fun members(id: Long) = repo.members(id)
    fun companyGroups(id: Long) = groupType.flatMapLatest { repo.companyGroups(id, it) }
    val pagedCompanies = groupType.flatMapLatest { repo.pagedCompanies(it) }
    fun companyCategoryCounts(id: Long) = groupType.flatMapLatest { repo.companyCategoryCounts(id, it) }
    fun pagedGroups(companyId: Long, type: String) = groupType.flatMapLatest { repo.pagedGroups(companyId, type, it) }
    fun pagedSoloArtists(companyId: Long) = groupType.flatMapLatest { repo.pagedSoloArtists(companyId, it) }
    fun groupsByGeneration(generation: String, international: Boolean) =
        groupType.flatMapLatest { repo.groupsByGeneration(generation, international, it) }
    val randomTarget = _randomTarget.asStateFlow()
    private val _randomLoading = MutableStateFlow(false)
    val randomLoading = _randomLoading.asStateFlow()
    private val _randomError = MutableStateFlow<String?>(null)
    val randomError = _randomError.asStateFlow()
    private val favoriteMutex = Mutex()
    fun discoverRandom() {
        if (_randomLoading.value) return
        viewModelScope.launch {
            _randomLoading.value = true
            _randomError.value = null
            try {
                val type = groupType.value
                val target = repo.randomTarget(type)
                _randomTarget.value = target.takeIf { groupType.value == type }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _randomTarget.value = null
                _randomError.value = error.message ?: "随机发现失败，请重试"
            } finally {
                _randomLoading.value = false
            }
        }
    }
    fun favoriteState(id: Long, type: String) = repo.favoriteState(id, type)
    val favorites = groupType.flatMapLatest { repo.favorites(kind = it) }

    fun setFavorite(id: Long, type: String, favorite: Boolean, confirmedBias: Boolean = false) =
        editFavorite { repo.setFavorite(id, type, favorite, confirmedBias) }

    fun setBias(id: Long, type: String, isBias: Boolean) =
        editFavorite { repo.setBias(id, type, isBias) }

    private fun editFavorite(change: suspend () -> Unit) {
        if (applyingImport) return
        viewModelScope.launch {
            favoriteMutex.withLock {
                if (!applyingImport) change()
            }
        }
    }

    private var pendingImport: DatabaseImportPreview? = null
    private var previewRevision = 0
    private var inspection: kotlinx.coroutines.Job? = null
    private var applyingImport = false
    private val _replacementCount = MutableStateFlow(0)
    val replacementCount = _replacementCount.asStateFlow()
    private val startup get() = getApplication<KPopLibraryApp>().libraryStartup

    internal fun openBundledUpdate(preview: DatabaseImportPreview) {
        if (applyingImport) return
        inspection?.cancel()
        showImportPreview(preview)
    }

    fun postponeBundledUpdate() {
        cancelDatabaseTransfer()
        startup.clearPendingUpdate()
    }

    private fun showImportPreview(preview: DatabaseImportPreview) {
        pendingImport = preview
        _databaseTransferState.value = DatabaseTransferUiState.ImportPreview(
            preview.target.counts(), preview.decisions, !preview.custom, ++previewRevision
        )
    }
    private val _databaseTransferState =
        MutableStateFlow<DatabaseTransferUiState>(DatabaseTransferUiState.Idle)
    val databaseTransferState = _databaseTransferState.asStateFlow()

    fun inspectImport(uri: Uri) {
        if (_databaseTransferState.value is DatabaseTransferUiState.Working) return
        inspection = viewModelScope.launch {
            pendingImport = null
            _databaseTransferState.value = DatabaseTransferUiState.Working("正在校验导入文件…")
            try {
                val preview = withContext(Dispatchers.IO) {
                    databaseTransfer.preview(databaseTransfer.readAndValidate(uri))
                }
                showImportPreview(preview)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _databaseTransferState.value = DatabaseTransferUiState.Failure(
                    "导入失败：${error.message ?: "未知错误"}")
            }
        }
    }

    fun confirmImport(confirmRemoval: Boolean) {
        if (_databaseTransferState.value !is DatabaseTransferUiState.ImportPreview) return
        val preview = pendingImport ?: return
        applyingImport = true
        _databaseTransferState.value = DatabaseTransferUiState.Working("正在应用数据库…")
        viewModelScope.launch {
            try {
                val result = favoriteMutex.withLock {
                    withContext(Dispatchers.IO) { databaseTransfer.apply(preview, confirmRemoval) }
                }
                when (result) {
                    DatabaseImportResult.Applied -> {
                        pendingImport = null
                        startup.clearPendingUpdate()
                        _replacementCount.value++
                        _databaseTransferState.value = DatabaseTransferUiState.Success("资料替换成功")
                    }
                    is DatabaseImportResult.Changed -> showImportPreview(result.preview)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _databaseTransferState.value = DatabaseTransferUiState.Failure(
                    "导入失败：${error.message ?: "事务已回滚"}")
            } finally {
                applyingImport = false
            }
        }
    }

    fun exportDatabase(uri: Uri) {
        if (_databaseTransferState.value is DatabaseTransferUiState.Working) return
        viewModelScope.launch {
            _databaseTransferState.value = DatabaseTransferUiState.Working("正在导出数据库…")
            runCatching {
                withContext(Dispatchers.IO) { databaseTransfer.export(uri) }
            }.onSuccess { counts ->
                _databaseTransferState.value = DatabaseTransferUiState.Success(
                    "导出成功：${counts.companies} 个公司，${counts.groups} 个团体，${counts.artists} 个艺人"
                )
            }.onFailure { error ->
                _databaseTransferState.value = DatabaseTransferUiState.Failure(
                    "导出失败：${error.message ?: "未知错误"}"
                )
            }
        }
    }

    fun cancelDatabaseTransfer() {
        if (applyingImport) return
        inspection?.cancel()
        inspection = null
        pendingImport = null
        _databaseTransferState.value = DatabaseTransferUiState.Idle
    }
}

@Immutable
data class SearchUiState(
    val artists: List<ArtistSearchItem>,
    val groups: List<GroupSearchItem>,
    val companies: List<CompanySearchItem>
)

sealed interface DatabaseTransferUiState {
    data object Idle : DatabaseTransferUiState
    data class Working(val message: String) : DatabaseTransferUiState
    data class ImportPreview(
        val counts: DatabaseImportCounts,
        val decisions: List<FavoriteTransferDecision>,
        val bundled: Boolean,
        val revision: Int
    ) : DatabaseTransferUiState
    data class Success(val message: String) : DatabaseTransferUiState
    data class Failure(val message: String) : DatabaseTransferUiState
}

@Immutable
data class DaysMatterUiState(
    val dateText: String = "",
    val birthdays: List<BirthdayUiModel> = emptyList(),
    val debuts: List<DebutUiModel> = emptyList(),
    val isLoaded: Boolean = false,
    val isToday: Boolean = true,
    val date: LocalDate? = null
) {
    val favoriteBirthdays: List<BirthdayUiModel> get() = birthdays.filter { it.isFavorite }
    val favoriteDebuts: List<DebutUiModel> get() = debuts.filter { it.isFavorite }
    val hasFavoriteEvents: Boolean get() = favoriteBirthdays.isNotEmpty() || favoriteDebuts.isNotEmpty()
    val isEmpty: Boolean get() = birthdays.isEmpty() && debuts.isEmpty()
}

@Immutable
data class FavoriteAlertInfo(
    val favoriteBirthdays: List<BirthdayUiModel>,
    val favoriteDebuts: List<DebutUiModel>,
    val date: LocalDate = LocalDate.now()
) {
    val totalCount: Int get() = favoriteBirthdays.size + favoriteDebuts.size

    fun summary(isBias: Boolean): String {
        val artists = favoriteBirthdays.filter { it.isBias == isBias }.joinToString("、") { it.name }
        val groups = favoriteDebuts.filter { it.isBias == isBias }.joinToString("、") { it.name }
        return buildList {
            if (artists.isNotEmpty()) add(if (isBias) "♥ $artists 生日快乐！" else "今天是你收藏的 $artists 的生日！")
            if (groups.isNotEmpty()) add(if (isBias) "♥ $groups 出道纪念日快乐！" else "今天是你收藏的 $groups 的出道纪念日！")
        }.joinToString("\n")
    }
}
