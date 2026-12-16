package com.flowseal.tgwsproxy

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        PyBridge.ensureStarted(this)
    }
}
