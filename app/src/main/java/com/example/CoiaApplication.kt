package com.example

import android.app.Application
import com.example.ai.CopilotAiRepository
import com.example.data.local.CoiaDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.CoiaRepository
import com.example.obd2.Obd2Manager
import com.example.update.AppUpdateCoordinator

class CoiaApplication : Application() {

    val database: CoiaDatabase by lazy { CoiaDatabase.getInstance(this) }
    val preferencesRepository: UserPreferencesRepository by lazy { UserPreferencesRepository(this) }
    val coiaRepository: CoiaRepository by lazy { CoiaRepository(database) }
    val obd2Manager: Obd2Manager by lazy { Obd2Manager(this) }
    val copilotAiRepository: CopilotAiRepository by lazy { CopilotAiRepository() }
    val appUpdateCoordinator: AppUpdateCoordinator by lazy {
        AppUpdateCoordinator(this, preferencesRepository)
    }
}
