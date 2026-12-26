package com.muaraai.sonora

import android.app.Application

class AppContainer(app: Application) {
    val application: Application = app
}

class SonoraApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
