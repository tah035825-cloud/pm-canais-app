package com.streambox.tv

import android.app.Application
import com.streambox.tv.data.IptvRepository
import com.streambox.tv.data.local.AppDatabase
import com.streambox.tv.data.local.ParentalPreferences

class StreamBoxApp : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var repository: IptvRepository
        private set
    lateinit var parentalPrefs: ParentalPreferences
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        repository = IptvRepository(this, database)
        parentalPrefs = ParentalPreferences(this)
    }
}
