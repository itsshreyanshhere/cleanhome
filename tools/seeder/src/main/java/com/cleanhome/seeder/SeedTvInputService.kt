package com.cleanhome.seeder

import android.media.tv.TvInputService
import android.net.Uri
import android.view.Surface

/** Test-only TV input so CleanHome's Inputs shelf has something to show on an emulator without HDMI. */
class SeedTvInputService : TvInputService() {
    override fun onCreateSession(inputId: String): Session = object : Session(this) {
        override fun onRelease() {}
        override fun onSetSurface(surface: Surface?) = true
        override fun onSetStreamVolume(volume: Float) {}
        override fun onTune(channelUri: Uri?) = false
        override fun onSetCaptionEnabled(enabled: Boolean) {}
    }
}
