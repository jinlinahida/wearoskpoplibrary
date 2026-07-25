package com.kpoplibrary.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.kpoplibrary.data.LibraryDatabase
import com.kpoplibrary.data.LibraryRepository
import com.kpoplibrary.data.ArtistSearchItem
import com.kpoplibrary.data.GroupSearchItem
import com.kpoplibrary.data.CompanySearchItem
import com.kpoplibrary.data.RandomTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted

@OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = LibraryRepository(LibraryDatabase.get(app).libraryDao())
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
    fun artist(id: Long) = repo.artist(id)
    fun tags() = repo.tags()
    fun tag(id: Long) = repo.tag(id)
    fun artistTags(id: Long) = repo.artistTags(id)
    fun artistsByTag(id: Long) = repo.artistsByTag(id)
    fun group(id: Long) = repo.group(id)
    fun company(id: Long) = repo.company(id)
    fun members(id: Long) = repo.members(id)
    fun companyGroups(id: Long) = repo.companyGroups(id)
    val pagedCompanies = repo.pagedCompanies().cachedIn(viewModelScope)
    fun companyCategoryCounts(id: Long) = repo.companyCategoryCounts(id)
    fun pagedGroups(companyId: Long, type: String) = repo.pagedGroups(companyId, type).cachedIn(viewModelScope)
    fun pagedSoloArtists(companyId: Long) = repo.pagedSoloArtists(companyId).cachedIn(viewModelScope)
    fun groupsByGeneration(generation: String) = repo.groupsByGeneration(generation)
    private val _randomTarget = MutableStateFlow<RandomTarget?>(null)
    val randomTarget = _randomTarget.asStateFlow()
    private val _randomLoading = MutableStateFlow(false)
    val randomLoading = _randomLoading.asStateFlow()
    fun discoverRandom() {
        if (_randomLoading.value) return
        viewModelScope.launch {
            _randomLoading.value = true
            _randomTarget.value = repo.randomTarget()
            _randomLoading.value = false
        }
    }
    fun isFavorite(id: Long, type: String) = repo.isFavorite(id, type)
    fun favorites(type: String) = repo.favorites(type)
    fun toggleFavorite(id: Long, type: String, favorite: Boolean) {
        viewModelScope.launch { repo.setFavorite(id, type, favorite) }
    }
}

data class SearchUiState(
    val artists: List<ArtistSearchItem>,
    val groups: List<GroupSearchItem>,
    val companies: List<CompanySearchItem>
)
