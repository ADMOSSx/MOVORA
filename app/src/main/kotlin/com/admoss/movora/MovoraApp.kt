package com.admoss.movora

import android.app.Application
import com.admoss.movora.data.MovoraDatabase
import com.admoss.movora.data.SettingsStore
import com.admoss.movora.library.LibraryRepository
import com.admoss.movora.sharing.TransferCoordinator
import com.admoss.movora.sharing.TransferHost
import com.admoss.movora.sharing.TransferSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** App-wide singletons. Interrupted transfers are marked as such on every start. */
class MovoraApp : Application(), TransferHost {
    val database: MovoraDatabase by lazy { MovoraDatabase.create(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val repository: LibraryRepository by lazy { LibraryRepository(this, database) }
    override val coordinator: TransferCoordinator by lazy { TransferCoordinator(this, database, settings, repository) }

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(Dispatchers.IO).launch { TransferSessionStore(database).recoverAfterRestart() }
    }
}
