package com.example.autoclicker

import android.app.Application
import com.example.autoclicker.data.db.AppDatabase
import com.example.autoclicker.util.AppLogger

class App : Application() {

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(this)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppLogger.init(this)
        AppLogger.info(TAG, "Application 初始化完成")
    }

    companion object {
        private const val TAG = "App"

        lateinit var instance: App
            private set
    }
}
