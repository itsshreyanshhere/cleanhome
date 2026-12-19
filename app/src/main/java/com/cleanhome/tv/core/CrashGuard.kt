package com.cleanhome.tv.core

import android.content.Context
import android.content.SharedPreferences
import android.util.Log

/**
 * Crash-loop protection. CleanHome is the HOME activity, so the system relaunches it after a crash.
 * Every crash is timestamped; two or more within [WINDOW_MS] put the next launches into safe mode
 * (a plain apps grid with no providers, no listener data and no images beyond icons).
 */
object CrashGuard {
    private const val PREFS = "crash_guard"
    private const val KEY_TIMES = "times"
    private const val KEY_LAST = "last"
    const val WINDOW_MS = 5 * 60 * 1000L
    private const val THRESHOLD = 2

    fun install(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val now = System.currentTimeMillis()
                val times = recent(prefs, now) + now
                prefs.edit()
                    .putString(KEY_TIMES, times.joinToString(","))
                    .putString(KEY_LAST, "${java.util.Date(now)}\n" + Log.getStackTraceString(error).take(4000))
                    .commit()
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun isSafeMode(context: Context): Boolean = safely("crash guard read", false) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        recent(prefs, System.currentTimeMillis()).size >= THRESHOLD
    }

    fun lastCrash(context: Context): String? = safely("crash guard last", null) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST, null)
    }

    fun clear(context: Context) {
        safely("crash guard clear", Unit) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_TIMES).apply()
        }
    }

    private fun recent(prefs: SharedPreferences, now: Long): List<Long> =
        (prefs.getString(KEY_TIMES, "") ?: "").split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { now - it in 0..WINDOW_MS }
}
