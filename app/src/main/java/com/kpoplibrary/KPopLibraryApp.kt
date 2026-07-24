package com.kpoplibrary

import android.app.Application
import androidx.room.withTransaction
import com.kpoplibrary.data.DatabaseSeedLoader
import com.kpoplibrary.data.LibraryDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class KPopLibraryApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val database = LibraryDatabase.get(this)
        CoroutineScope(Dispatchers.IO).launch {
            val dao = database.libraryDao()
            if (dao.databaseInfoCount() == 0) {
                val seed = DatabaseSeedLoader.load(assets)
                database.withTransaction {
                    dao.insertCompanies(seed.companies)
                    dao.insertGroups(seed.groups)
                    dao.insertArtists(seed.artists)
                    dao.insertDatabaseInfo(seed.databaseInfo)
                }
            }
        }
    }
}
