package com.speedlimithud.app

import android.app.Application
import com.speedlimithud.app.data.local.AppDatabase
import com.speedlimithud.app.data.local.PreferencesManager
import com.speedlimithud.app.data.remote.OverpassApiClient
import com.speedlimithud.app.data.repository.SpeedLimitRepository

class SpeedLimitApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var preferences: PreferencesManager
        private set
    lateinit var repository: SpeedLimitRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        preferences = PreferencesManager(this)
        repository = SpeedLimitRepository(
            roadDao = database.roadSegmentDao(),
            verifiedSignDao = database.verifiedSignDao(),
            communityReportDao = database.communityReportDao(),
            overpassClient = OverpassApiClient()
        )
    }
}
