package com.cleanhome.tv

import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import com.cleanhome.tv.apps.AppFilter
import com.cleanhome.tv.apps.AppOrdering
import com.cleanhome.tv.apps.OrderMode
import com.cleanhome.tv.apps.UsageSignals
import com.cleanhome.tv.system.InputFilter
import com.cleanhome.tv.system.InputOrdering
import com.cleanhome.tv.system.RawInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules derived from what the Haier MatrixTV (MediaTek, Android TV 14) actually reports. */
class TvRulesTest {
    private val mtk = "com.mediatek.tvinput"
    private fun raw(id: String, label: String, passthrough: Boolean, type: Int, state: Int, pkg: String = mtk, system: Boolean = true) =
        RawInput(id, label, passthrough, type, state, pkg, system)

    private val haierInputs = listOf(
        raw("$mtk/.tuner.TunerInputService/HW0", "Antenna", false, TvInputInfo.TYPE_TUNER, 0),
        raw("$mtk/.tuner.AnalogInputService/HW1", "ATV", false, TvInputInfo.TYPE_TUNER, 0),
        raw("$mtk/.tuner.CableInputService/HW0", "Cable", false, TvInputInfo.TYPE_TUNER, 0),
        raw("$mtk/.tuner.SatelliteInputService/HW0", "Satellite", false, TvInputInfo.TYPE_TUNER, 0),
        raw("com.google.android.videos/.TvInputService", "Google Play Movies", false, TvInputInfo.TYPE_TUNER, 0, "com.google.android.videos"),
        raw("com.graymatrix.did/.TvInputService", "ZEE5", false, TvInputInfo.TYPE_TUNER, 0, "com.graymatrix.did", system = false),
        raw("$mtk/.hdmi.HDMIInputService/HW6", "HDMI 2", true, TvInputInfo.TYPE_HDMI, 1),
        raw("$mtk/.hdmi.HDMIInputService/HW5", "HDMI 1", true, TvInputInfo.TYPE_HDMI, 1),
        raw("$mtk/.hdmi.HDMIInputService/HW8", "HDMI 4", true, TvInputInfo.TYPE_HDMI, 1),
        raw("$mtk/.hdmi.HDMIInputService/HW7", "HDMI 3", true, TvInputInfo.TYPE_HDMI, 1),
        raw("$mtk/.composite.CompositeInputService/HW2", "AV", true, TvInputInfo.TYPE_COMPOSITE, 2),
    )

    @Test fun haierInputs_becomeLiveTvPlusPorts() {
        val shelf = InputOrdering.sort(InputFilter.hardwareOnly(haierInputs))
        assertEquals(listOf("Live TV", "HDMI 1", "HDMI 2", "HDMI 3", "HDMI 4", "AV"), shelf.map { it.label })
        assertEquals("$mtk/.tuner.TunerInputService/HW0", shelf.first().id) // opens via the digital tuner
        assertTrue(shelf.first().isTuner)
    }

    @Test fun noPorts_fallsBackToSystemTunersOnly() {
        val shelf = InputFilter.hardwareOnly(haierInputs.filter { !it.passthrough })
        assertEquals(listOf("Live TV"), shelf.map { it.label })
        assertTrue(InputFilter.hardwareOnly(listOf(haierInputs[5])).isEmpty()) // an app's input alone shows nothing
    }

    @Test fun appFilter_dropsSystemPhoneLaunchersAndExcluded() {
        val excluded = setOf("com.android.tv.settings", "com.mediatek.wwtv.tvcenter", "com.haier.launcher.haiermatrix")
        assertFalse(AppFilter.keep("mediatek.factorymenu.ui", leanback = false, systemNotUpdated = true, excluded))
        assertFalse(AppFilter.keep("com.haier.bt_pair_tips", leanback = false, systemNotUpdated = true, excluded))
        assertFalse(AppFilter.keep("com.android.tv.settings", leanback = true, systemNotUpdated = true, excluded))
        assertFalse(AppFilter.keep("com.haier.launcher.haiermatrix", leanback = true, systemNotUpdated = true, excluded))
        assertTrue(AppFilter.keep("com.netflix.ninja", leanback = true, systemNotUpdated = true, excluded))
        assertTrue(AppFilter.keep("com.example.sideloaded", leanback = false, systemNotUpdated = false, excluded))
    }

    @Test fun neverOpened_followsPreferredList_thenAlphabetical() {
        data class A(val pkg: String, val label: String)
        val apps = listOf(
            A("com.sonyliv", "Sony LIV"), A("com.apple.atve.androidtv.appletv", "Apple TV"),
            A("in.startv.hotstar", "JioHotstar"), A("com.google.android.youtube.tvmusic", "YouTube Music"),
            A("com.amazon.amazonvideo.livingroom", "Prime Video"), A("com.netflix.ninja", "Netflix"),
            A("com.google.android.youtube.tv", "YouTube"), A("com.graymatrix.did", "ZEE5"),
        )
        val order = AppOrdering.order(apps, { it.pkg }, { it.label }, OrderMode.LAST_OPENED, UsageSignals(), 0L).map { it.label }
        assertEquals(listOf("Netflix", "YouTube", "Prime Video", "JioHotstar", "Apple TV", "Sony LIV", "YouTube Music", "ZEE5"), order)
    }

    @Test fun lastOpenedStreamingServiceComesFirst() {
        data class A(val pkg: String, val label: String)
        val apps = listOf(A("com.netflix.ninja", "Netflix"), A("in.startv.hotstar", "JioHotstar"), A("com.google.android.youtube.tv", "YouTube"))
        val now = 1_800_000_000_000L
        val signals = UsageSignals(systemLast = mapOf("in.startv.hotstar" to now - 60_000, "com.google.android.youtube.tv" to now - 3_600_000))
        val order = AppOrdering.order(apps, { it.pkg }, { it.label }, OrderMode.LAST_OPENED, signals, now).map { it.label }
        assertEquals(listOf("JioHotstar", "YouTube", "Netflix"), order)
    }
}
