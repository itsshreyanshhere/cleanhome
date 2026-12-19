package com.cleanhome.tv.overlay

import android.content.Context
import com.cleanhome.tv.core.safely

/** Checkpoints the tracker in SharedPreferences (the storage CleanHome already uses). */
object ScreenTimeStore {
    private const val PREFS = "screen_time"

    fun save(context: Context, s: ScreenTimeSnapshot) = safely("screen time save", Unit) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("session", s.sessionMs).putLong("today", s.todayMs).putLong("day", s.day)
            .putLong("last_seen", s.lastSeen).putLong("off_at", s.screenOffAt ?: -1).putLong("on_at", s.lastScreenOnAt ?: -1)
            .apply()
    }

    fun load(context: Context): ScreenTimeSnapshot? = safely("screen time load", null) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("last_seen")) return@safely null
        ScreenTimeSnapshot(
            sessionMs = p.getLong("session", 0), todayMs = p.getLong("today", 0), day = p.getLong("day", 0),
            lastSeen = p.getLong("last_seen", 0),
            screenOffAt = p.getLong("off_at", -1).takeIf { it >= 0 },
            lastScreenOnAt = p.getLong("on_at", -1).takeIf { it >= 0 },
        )
    }
}
