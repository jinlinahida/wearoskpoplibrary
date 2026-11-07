package com.kpoplibrary.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.kpoplibrary.data.DatabaseImportCounts
import com.kpoplibrary.data.DatabaseSnapshot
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
    val query = MutableStateFlow("")
    val results = query
        .debounce(250)
        .map { it.trim() }
        .distinctUntilChanged()
        .flatMapLatest { text ->
            if (text.isBlank()) {
                flowOf(null)
            } else {
                repo.search(text).let { streams ->
                    combine(streams.artists, streams.groups, streams.companies) { artists, groups, companies ->
                        SearchUiState(artists, groups, companies)
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val databaseInfo = repo.databaseInfo().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _selectedDaysMatterDate = MutableStateFlow(LocalDate.now())
    val selectedDaysMatterDate: StateFlow<LocalDate> = _selectedDaysMatterDate.asStateFlow()

    private val _calendarViewingMonth = MutableStateFlow(YearMonth.now())
    val calendarViewingMonth: StateFlow<YearMonth> = _calendarViewingMonth.asStateFlow()

    val monthEventDays: StateFlow<Set<Int>> = _calendarViewingMonth
        .flatMapLatest { ym -> repo.eventDaysInMonth(ym.monthValue) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val daysMatterState = _selectedDaysMatterDate.flatMapLatest { date ->
        combine(
            repo.todayBirthdays(date),
            repo.todayDebuts(date)
        ) { birthdays, debuts ->
            val today = LocalDate.now()
            val isToday = date == today
            val dayOfWeek = when (date.dayOfWeek) {
                java.time.DayOfWeek.MONDAY -> "星期一"
                java.time.DayOfWeek.TUESDAY -> "星期二"
                java.time.DayOfWeek.WEDNESDAY -> "星期三"
                java.time.DayOfWeek.THURSDAY -> "星期四"
                java.time.DayOfWeek.FRIDAY -> "星期五"
                java.time.DayOfWeek.SATURDAY -> "星期六"
                java.time.DayOfWeek.SUNDAY -> "星期日"
            }
            val dateText = "${date.monthValue}月${date.dayOfMonth}日 · $dayOfWeek"
            DaysMatterUiState(
                dateText = dateText,
                birthdays = birthdays,
                debuts = debuts,
                isLoaded = true,
                isToday = isToday
            )
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        DaysMatterUiState()
    )

    fun selectDaysMatterDate(date: LocalDate) {
        _selectedDaysMatterDate.value = date
        _calendarViewingMonth.value = YearMonth.from(date)
    }

    fun resetDaysMatterDateToToday() {
        selectDaysMatterDate(LocalDate.now())
    }

    fun setCalendarViewingMonth(ym: YearMonth) {
        _calendarViewingMonth.value = ym
    }

    fun previousCalendarMonth() {
        _calendarViewingMonth.value = _calendarViewingMonth.value.minusMonths(1)
    }

    fun nextCalendarMonth() {
        _calendarViewingMonth.value = _calendarViewingMonth.value.plusMonths(1)
    }

    private val _favoriteAlert = MutableStateFlow<FavoriteAlertInfo?>(null)
    val favoriteAlert = _favoriteAlert.asStateFlow()

    fun dismissFavoriteAlert(prefs: AppPreferences? = null) {
        _favoriteAlert.value = null
        prefs?.persistLastAnniversaryAlertDate(LocalDate.now().toString())
    }

    fun checkFavoriteAlertIfNeeded(prefs: AppPreferences) {
        val todayStr = LocalDate.now().toString()
        if (!prefs.shouldShowAnniversaryAlert(todayStr)) return

        val state = daysMatterState.value
        if (!state.isLoaded || !state.isToday) return

        if (state.hasFavoriteEvents) {
            _favoriteAlert.value = FavoriteAlertInfo(
                favoriteBirthdays = state.favoriteBirthdays,
                favoriteDebuts = state.favoriteDebuts
            )
        }
    }
    fun artist(id: Long) = repo.artist(id)
    fun artistAliases(id: Long) = repo.artistAliases(id)
    fun artistImages(id: Long): List<String> = com.kpoplibrary.data.ImageAssetManager.getArtistImages(id)
    fun tags() = repo.tags()
    fun tag(id: Long) = repo.tag(id)
    fun artistTags(id: Long) = repo.artistTags(id)
    fun artistsByTag(id: Long) = repo.artistsByTag(id)
    fun group(id: Long) = repo.group(id)
    fun groupImages(id: Long): List<String> = com.kpoplibrary.data.ImageAssetManager.getGroupImages(id)
    fun company(id: Long) = repo.company(id)
    fun members(id: Long) = repo.members(id)
    fun companyGroups(id: Long) = repo.companyGroups(id)
    val pagedCompanies = repo.pagedCompanies()
    fun companyCategoryCounts(id: Long) = repo.companyCategoryCounts(id)
    fun pagedGroups(companyId: Long, type: String) = repo.pagedGroups(companyId, type)
    fun pagedSoloArtists(companyId: Long) = repo.pagedSoloArtists(companyId)
    fun groupsByGeneration(generation: String, international: Boolean) =
        repo.groupsByGeneration(generation, international)
    private val _randomTarget = MutableStateFlow<RandomTarget?>(null)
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
                _randomTarget.value = repo.randomTarget()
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
    fun isFavorite(id: Long, type: String) = repo.isFavorite(id, type)
    fun favorites(type: String) = repo.favorites(type)
    fun toggleFavorite(id: Long, type: String, favorite: Boolean) {
        viewModelScope.launch {
            favoriteMutex.withLock { repo.setFavorite(id, type, favorite) }
        }
    }

    private var pendingImport: DatabaseSnapshot? = null
    private val _databaseTransferState =
        MutableStateFlow<DatabaseTransferUiState>(DatabaseTransferUiState.Idle)
    val databaseTransferState = _databaseTransferState.asStateFlow()

    fun inspectImport(uri: Uri) {
        if (_databaseTransferState.value is DatabaseTransferUiState.Working) return
        viewModelScope.launch {
            pendingImport = null
            _databaseTransferState.value = DatabaseTransferUiState.Working("正在校验导入文件…")
            runCatching {
                withContext(Dispatchers.IO) { databaseTransfer.readAndValidate(uri) }
            }.onSuccess { snapshot ->
                pendingImport = snapshot
                _databaseTransferState.value = DatabaseTransferUiState.ImportPreview(snapshot.counts())
            }.onFailure { error ->
                _databaseTransferState.value = DatabaseTransferUiState.Failure(
                    "导入失败：${error.message ?: "未知错误"}"
                )
            }
        }
    }

    fun confirmImport() {
        if (_databaseTransferState.value !is DatabaseTransferUiState.ImportPreview) return
        val snapshot = pendingImport ?: return
        viewModelScope.launch {
            _databaseTransferState.value = DatabaseTransferUiState.Working("正在应用数据库…")
            runCatching {
                withContext(Dispatchers.IO) {
                    databaseTransfer.apply(snapshot)
                }
            }.onSuccess {
                pendingImport = null
                _databaseTransferState.value = DatabaseTransferUiState.Success("导入成功")
            }.onFailure { error ->
                _databaseTransferState.value = DatabaseTransferUiState.Failure(
                    "导入失败：${error.message ?: "事务已回滚"}"
                )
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
    data class ImportPreview(val counts: DatabaseImportCounts) : DatabaseTransferUiState
    data class Success(val message: String) : DatabaseTransferUiState
    data class Failure(val message: String) : DatabaseTransferUiState
}

@Immutable
data class DaysMatterUiState(
    val dateText: String = "",
    val birthdays: List<BirthdayUiModel> = emptyList(),
    val debuts: List<DebutUiModel> = emptyList(),
    val isLoaded: Boolean = false,
    val isToday: Boolean = true
) {
    val favoriteBirthdays: List<BirthdayUiModel> get() = birthdays.filter { it.isFavorite }
    val favoriteDebuts: List<DebutUiModel> get() = debuts.filter { it.isFavorite }
    val hasFavoriteEvents: Boolean get() = favoriteBirthdays.isNotEmpty() || favoriteDebuts.isNotEmpty()
    val isEmpty: Boolean get() = birthdays.isEmpty() && debuts.isEmpty()
}

@Immutable
data class FavoriteAlertInfo(
    val favoriteBirthdays: List<BirthdayUiModel>,
    val favoriteDebuts: List<DebutUiModel>
) {
    val totalCount: Int get() = favoriteBirthdays.size + favoriteDebuts.size
}
