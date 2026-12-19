package com.kpoplibrary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kpoplibrary.data.LibraryStartupState
import com.kpoplibrary.ui.LibraryStartupScreen
import com.kpoplibrary.ui.LibraryApp
import com.kpoplibrary.ui.LibraryViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startup = (application as KPopLibraryApp).libraryStartup
        setContent {
            val state by startup.state.collectAsStateWithLifecycle()
            when (val current = state) {
                is LibraryStartupState.Ready -> LibraryApp(viewModel(), current, startup::start)
                LibraryStartupState.Loading -> LibraryStartupScreen(null, startup::start)
                is LibraryStartupState.Unavailable -> LibraryStartupScreen(current.message, startup::start)
            }
        }
    }
}
