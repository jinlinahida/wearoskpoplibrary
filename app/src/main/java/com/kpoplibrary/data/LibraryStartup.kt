package com.kpoplibrary.data

import android.app.Application
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface LibraryStartupState {
    data object Loading : LibraryStartupState
    data class Ready(
        val update: DatabaseImportPreview? = null,
        val updateFailed: Boolean = false,
        val retrying: Boolean = false
    ) : LibraryStartupState
    data class Unavailable(val message: String) : LibraryStartupState
}

internal class LibraryStartup(
    app: Application,
    private val openDatabase: () -> LibraryDatabase = { LibraryDatabase.get(app) },
    private val synchronize: suspend (LibraryDatabase) -> DatabaseImportPreview? =
        { DatabaseTransferManager(app, it).syncBundledSeedIfNeeded() }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow<LibraryStartupState>(LibraryStartupState.Loading)
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        val old = mutableState.value as? LibraryStartupState.Ready
        mutableState.value = old?.copy(retrying = true) ?: LibraryStartupState.Loading
        job = scope.launch {
            var database: LibraryDatabase? = null
            var stage = "打开数据库"
            val result = try {
                val opened = openDatabase()
                database = opened
                hasUsableData(opened)
                stage = "同步内置资料"
                val update = synchronize(opened)
                stage = "验证资料库"
                check(hasUsableData(opened))
                LibraryStartupState.Ready(update)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("LibraryStartup", stage, error)
                val readable = try {
                    database?.let { hasUsableData(it) } == true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (readError: Exception) {
                    Log.e("LibraryStartup", "检查原资料库", readError)
                    false
                }
                if (readable) LibraryStartupState.Ready(updateFailed = true)
                else LibraryStartupState.Unavailable("${stage}失败")
            }
            synchronized(this@LibraryStartup) {
                job = null
                mutableState.value = result
            }
        }
    }

    fun clearPendingUpdate() {
        val current = mutableState.value as? LibraryStartupState.Ready ?: return
        mutableState.compareAndSet(current, current.copy(update = null))
    }

    private suspend fun hasUsableData(database: LibraryDatabase): Boolean = database.withTransaction {
        val dao = database.libraryDao()
        val info = dao.databaseInfoValue()
        dao.companyCount()
        dao.groupCount()
        dao.artistCount()
        info != null && info.databaseVersion > 0 && info.lastUpdateDate.isNotBlank()
    }
}
