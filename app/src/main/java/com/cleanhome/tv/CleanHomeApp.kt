package com.cleanhome.tv

import android.app.Application
import com.cleanhome.tv.core.CrashGuard

class CleanHomeApp : Application() {
    val controller: HomeController by lazy { HomeController(this) }

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
    }
}
