package com.kpoplibrary.ui.si

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kpoplibrary.si.SiChatHistoryStore
import com.kpoplibrary.si.SiHistoryChat
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

internal sealed interface SiHistoryState {
    data object Loading : SiHistoryState
    data object ReadError : SiHistoryState
    data class Ready(val chats: List<SiHistoryChat>) : SiHistoryState
}

/** 仅在历史列表及详情之间共享，不依赖当前服务商、密钥配置或请求组件。 */
internal class SiHistoryViewModel(
    private val store: SiChatHistoryStore,
    private val artistId: Long?,
) : ViewModel() {
    val artistOnly = artistId != null
    private val _state = MutableStateFlow<SiHistoryState>(SiHistoryState.Loading)
    val state = _state.asStateFlow()
    private val _deleteError = MutableStateFlow(false)
    val deleteError = _deleteError.asStateFlow()
    private var reader: Job? = null
    private var deletion: Job? = null

    init {
        reload()
    }

    fun reload() {
        reader?.cancel()
        _state.value = SiHistoryState.Loading
        _deleteError.value = false
        reader = viewModelScope.launch {
            store.chats(artistId)
                .catch { _state.value = SiHistoryState.ReadError }
                .collect { _state.value = SiHistoryState.Ready(it) }
        }
    }

    fun delete(chatId: UUID) = remove { store.delete(chatId) }

    fun clear() = remove { store.clear(artistId) }

    private fun remove(operation: suspend () -> Unit) {
        if (deletion?.isActive == true) return
        _deleteError.value = false
        deletion = viewModelScope.launch {
            try {
                operation()
                if (_state.value == SiHistoryState.ReadError) reload()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _deleteError.value = true
            }
        }
    }
}
