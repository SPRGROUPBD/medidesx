package com.example

import android.app.Application
import com.example.data.local.PharmacyDatabase
import com.example.data.local.PreferencesManager
import com.example.data.remote.FirebaseSyncManager
import com.example.data.repository.PharmacyRepository
import com.example.util.ExportManager
import com.example.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: PharmacyDatabase = PharmacyDatabase.getInstance(application)
    val preferences: PreferencesManager = PreferencesManager(application)
    val repository: PharmacyRepository = PharmacyRepository(database)
    val syncManager: FirebaseSyncManager = FirebaseSyncManager(application, database, preferences)
    val exportManager: ExportManager = ExportManager(application)
    val notificationHelper: NotificationHelper = NotificationHelper(application)
}

class MediDeskApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        FirebaseSyncManager.ensureFirebaseApp(this)
        container = AppContainer(this)
        appScope.launch {
            PharmacyDatabase.seedIfEmpty(container.database)
            container.syncManager.startRealtimeSync()
        }
    }
}
