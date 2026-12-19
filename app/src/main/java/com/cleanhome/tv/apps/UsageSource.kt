package com.cleanhome.tv.apps

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.cleanhome.tv.core.safely

/** Reads UsageStatsManager. Every call degrades to "no data" when usage access is missing. */
object UsageSource {
    private const val EVENTS_WINDOW_MS = 30L * 24 * 60 * 60 * 1000
    private const val STATS_WINDOW_MS = 365L * 24 * 60 * 60 * 1000

    fun hasAccess(context: Context): Boolean = safely("usage access check", false) {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    /** Returns (last foreground time, foreground-entry times) per package; empty maps without access. */
    fun read(context: Context, now: Long = System.currentTimeMillis()): Pair<Map<String, Long>, Map<String, List<Long>>> {
        if (!hasAccess(context)) return emptyMap<String, Long>() to emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java)
            ?: return emptyMap<String, Long>() to emptyMap()
        val last = HashMap<String, Long>()
        val launches = HashMap<String, MutableList<Long>>()

        safely("usage events", Unit) {
            val events = usm.queryEvents(now - EVENTS_WINDOW_MS, now)
            val e = UsageEvents.Event()
            var foreground: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                // MOVE_TO_FOREGROUND == ACTIVITY_RESUMED (1)
                if (e.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue
                val pkg = e.packageName ?: continue
                last[pkg] = maxOf(last[pkg] ?: 0L, e.timeStamp)
                if (pkg != foreground) launches.getOrPut(pkg) { ArrayList() }.add(e.timeStamp)
                foreground = pkg
            }
        }
        safely("usage stats", Unit) {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - STATS_WINDOW_MS, now)?.forEach { st ->
                if (st.totalTimeInForeground > 0 && st.lastTimeUsed in 1..now) {
                    last[st.packageName] = maxOf(last[st.packageName] ?: 0L, st.lastTimeUsed)
                }
            }
        }
        return last to launches
    }
}
