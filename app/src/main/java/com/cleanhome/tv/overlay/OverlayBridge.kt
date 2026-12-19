package com.cleanhome.tv.overlay

import android.content.Context
import android.util.Log
import com.cleanhome.tv.core.TAG
import com.cleanhome.tv.core.safely

/**
 * In-process link between the launcher, the media listener and the overlay service. Everything here is optional:
 * if the accessibility service isn't enabled, nothing listens and the launcher behaves exactly as before.
 */
object OverlayBridge {
    /** True while CleanHome's own activity is resumed: the chip hides. Set from the activity lifecycle. */
    @Volatile var launcherResumed = false
        private set

    /** Wall-clock time continuous playback started, or null when nothing is playing (from the media listener). */
    @Volatile var playingSince: Long? = null
        private set

    @Volatile private var listener: (() -> Unit)? = null

    fun setListener(l: (() -> Unit)?) { listener = l }
    fun notifyChanged() { safely("overlay notify", Unit) { listener?.invoke() } }

    fun setLauncherResumed(resumed: Boolean) {
        if (launcherResumed == resumed) return
        launcherResumed = resumed
        notifyChanged()
    }

    fun setPlaying(playing: Boolean, now: Long = System.currentTimeMillis()) {
        val next = if (playing) (playingSince ?: now) else null
        if (next == playingSince) return
        playingSince = next
        notifyChanged()
    }

    /** Reset today's count: goes to the running service, or straight to storage if it isn't running. */
    @Volatile var resetTodayHandler: (() -> Unit)? = null
    fun resetToday(context: Context) = safely("reset today", Unit) {
        resetTodayHandler?.invoke() ?: ScreenTimeStore.load(context)?.let { ScreenTimeStore.save(context, it.copy(todayMs = 0)) }
    }
}

/** What Diagnostics shows about the overlay. */
object OverlayStatus {
    const val SERVICE = "com.cleanhome.tv/com.cleanhome.tv.overlay.ScreenTimeOverlayService"

    /** Whether the accessibility service is switched on in the TV's settings (enabled over adb). */
    fun serviceEnabled(context: Context): Boolean = safely("overlay enabled", false) {
        val am = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.id == SERVICE || it.id == "com.cleanhome.tv/.overlay.ScreenTimeOverlayService" }
    }

    @Volatile var connected = false
    @Volatile var sessionMs = 0L
    @Volatile var todayMs = 0L
    @Volatile var lastScreenOffAt: Long? = null
    @Volatile var lastScreenOnAt: Long? = null
    @Volatile var dreaming = false
    @Volatile var chipVisible = false
}

/**
 * Overlay failures are caught here and never reach the launcher's crash counter or safe mode. Each one removes the
 * chip and is logged; 2 within 5 minutes switch the overlay off until it's turned back on in options.
 */
object OverlayGuard {
    private const val PREFS_KEY_TOTAL = "failures_total"
    private const val PREFS_KEY_RECENT = "failures_recent"
    private const val WINDOW_MS = 5 * 60 * 1000L

    fun total(context: Context): Int = safely("failure count", 0) { OverlaySettings.prefs(context).getInt(PREFS_KEY_TOTAL, 0) }

    /** Runs [block]; on any failure calls [onFailure] (remove the chip), records it and may switch the overlay off. */
    inline fun run(context: Context, what: String, onFailure: () -> Unit, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "overlay: $what failed", t)
            try { onFailure() } catch (_: Throwable) {}
            record(context)
        }
    }

    fun record(context: Context, now: Long = System.currentTimeMillis()) {
        try {
            val p = OverlaySettings.prefs(context)
            val recent = (p.getString(PREFS_KEY_RECENT, "") ?: "").split(',').mapNotNull { it.toLongOrNull() }
                .filter { now - it in 0..WINDOW_MS } + now
            p.edit().putInt(PREFS_KEY_TOTAL, p.getInt(PREFS_KEY_TOTAL, 0) + 1)
                .putString(PREFS_KEY_RECENT, recent.joinToString(",")).apply()
            if (shouldDisable(recent, now)) OverlaySettings.update(context) { it.copy(disabledByFailures = true) }
        } catch (_: Throwable) {
        }
    }

    fun shouldDisable(failureTimes: List<Long>, now: Long): Boolean = failureTimes.count { now - it in 0..WINDOW_MS } >= 2
}
