package com.cleanhome.tv

import com.cleanhome.tv.apps.AppOrdering
import com.cleanhome.tv.apps.OrderMode
import com.cleanhome.tv.apps.UsageSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOrderingTest {
    private data class App(val pkg: String, val label: String)

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val apps = listOf(
        App("tv.netflix", "Netflix"), App("tv.youtube", "YouTube"), App("tv.prime", "Prime Video"),
        App("tv.zee", "zee5"), App("tv.apple", "Apple TV"), App("tv.hotstar", "Hotstar"),
    )

    private fun order(mode: OrderMode, s: UsageSignals) =
        AppOrdering.order(apps, { it.pkg }, { it.label }, mode, s, now).map { it.pkg }

    @Test fun lastOpened_usesMaxOfLauncherRecordAndSystemUsage() {
        val s = UsageSignals(
            launcherLaunches = mapOf("tv.netflix" to listOf(now - 5 * hour), "tv.youtube" to listOf(now - 1 * hour)),
            // Prime was opened 10 minutes ago via a remote shortcut button: only UsageStats knows.
            systemLast = mapOf("tv.prime" to now - 10 * 60_000L, "tv.netflix" to now - 2 * hour),
        )
        assertEquals(listOf("tv.prime", "tv.youtube", "tv.netflix"), order(OrderMode.LAST_OPENED, s).take(3))
        assertEquals(now - 2 * hour, AppOrdering.lastOpened("tv.netflix", s))
    }

    @Test fun neverOpenedAppsGoLast_alphabeticalIgnoringCase() {
        val s = UsageSignals(launcherLaunches = mapOf("tv.zee" to listOf(now - day)))
        assertEquals(listOf("tv.zee", "tv.apple", "tv.hotstar", "tv.netflix", "tv.prime", "tv.youtube"), order(OrderMode.LAST_OPENED, s))
    }

    @Test fun noSignalsAtAll_isPureAlphabetical() {
        // e.g. usage access not granted and CleanHome has never launched anything.
        assertEquals(listOf("tv.apple", "tv.hotstar", "tv.netflix", "tv.prime", "tv.youtube", "tv.zee"), order(OrderMode.LAST_OPENED, UsageSignals()))
        assertEquals(listOf("tv.apple", "tv.hotstar", "tv.netflix", "tv.prime", "tv.youtube", "tv.zee"), order(OrderMode.MOST_USED, UsageSignals()))
    }

    @Test fun withoutUsageAccess_fallsBackToOwnRecords() {
        val s = UsageSignals(launcherLaunches = mapOf("tv.hotstar" to listOf(now - hour), "tv.apple" to listOf(now - 3 * hour)))
        assertEquals(listOf("tv.hotstar", "tv.apple"), order(OrderMode.LAST_OPENED, s).take(2))
    }

    @Test fun mostUsed_decaysOldLaunches() {
        val s = UsageSignals(
            // 10 launches four weeks ago (each worth 1/16) vs 3 launches today.
            launcherLaunches = mapOf(
                "tv.netflix" to List(10) { now - 28 * day - it * hour },
                "tv.youtube" to List(3) { now - (it + 1) * hour },
                "tv.prime" to listOf(now - 10 * 60_000L), // most recent, but only once
            ),
        )
        assertEquals(listOf("tv.youtube", "tv.prime", "tv.netflix"), order(OrderMode.MOST_USED, s).take(3))
        assertEquals(listOf("tv.prime", "tv.youtube", "tv.netflix"), order(OrderMode.LAST_OPENED, s).take(3))
    }

    @Test fun decayedScore_halvesEverySevenDays() {
        assertEquals(1.0, AppOrdering.decayedScore(listOf(now), now), 1e-9)
        assertEquals(0.5, AppOrdering.decayedScore(listOf(now - 7 * day), now), 1e-9)
        assertEquals(0.25, AppOrdering.decayedScore(listOf(now - 14 * day), now), 1e-9)
        assertEquals(1.75, AppOrdering.decayedScore(listOf(now, now - 7 * day, now - 14 * day), now), 1e-9)
    }

    @Test fun mostUsed_countsALaunchSeenByBothSourcesOnce() {
        val t = now - hour
        val merged = AppOrdering.mergeLaunches(listOf(t), listOf(t + 2_000, t + 3 * hour))
        assertEquals(listOf(t, t + 3 * hour), merged)
        // Remote-button launches (system only) still count.
        val s = UsageSignals(
            launcherLaunches = mapOf("tv.netflix" to listOf(t)),
            systemLaunches = mapOf("tv.netflix" to listOf(t + 1_000), "tv.zee" to listOf(t - 60_000, t - 120_000)),
            systemLast = mapOf("tv.netflix" to t + 1_000, "tv.zee" to t - 60_000),
        )
        assertEquals(listOf("tv.zee", "tv.netflix"), order(OrderMode.MOST_USED, s).take(2))
    }

    @Test fun ties_breakByRecencyThenLabel() {
        val s = UsageSignals(launcherLaunches = mapOf("tv.prime" to listOf(now - hour), "tv.apple" to listOf(now - hour)))
        assertEquals(listOf("tv.apple", "tv.prime"), order(OrderMode.LAST_OPENED, s).take(2))
        val out = order(OrderMode.MOST_USED, s)
        assertTrue(out.indexOf("tv.apple") < out.indexOf("tv.prime"))
    }
}
