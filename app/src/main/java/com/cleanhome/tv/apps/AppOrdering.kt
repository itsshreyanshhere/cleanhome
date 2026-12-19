package com.cleanhome.tv.apps

import kotlin.math.max
import kotlin.math.pow

enum class OrderMode { LAST_OPENED, MOST_USED }

/**
 * Everything ordering needs, with no Android types so it can be unit tested.
 * @param launcherLaunches launch timestamps CleanHome recorded itself, per package.
 * @param systemLast last foreground time from UsageStatsManager (empty when usage access is missing).
 * @param systemLaunches foreground entries from UsageStatsManager events (empty when usage access is missing).
 */
data class UsageSignals(
    val launcherLaunches: Map<String, List<Long>> = emptyMap(),
    val systemLast: Map<String, Long> = emptyMap(),
    val systemLaunches: Map<String, List<Long>> = emptyMap(),
)

object AppOrdering {
    const val HALF_LIFE_MS = 7L * 24 * 60 * 60 * 1000

    /** Order for apps never opened yet: your streaming services first, then everything else A to Z. */
    val PREFERRED = listOf(
        "com.netflix.ninja",                       // Netflix
        "com.google.android.youtube.tv",           // YouTube
        "com.amazon.amazonvideo.livingroom",       // Prime Video
        "in.startv.hotstar",                       // JioHotstar
        "com.apple.atve.androidtv.appletv",        // Apple TV
    )
    /** A system foreground event this close to a CleanHome launch of the same package is the same launch. */
    const val SAME_LAUNCH_WINDOW_MS = 15_000L

    /** last-opened = max(CleanHome's own launch record, UsageStatsManager last foreground time); 0 = never. */
    fun lastOpened(pkg: String, s: UsageSignals): Long =
        max(s.launcherLaunches[pkg]?.maxOrNull() ?: 0L, s.systemLast[pkg] ?: 0L)

    /** Sum of 0.5^(age / halfLife) over every launch. */
    fun decayedScore(times: List<Long>, now: Long, halfLifeMs: Long = HALF_LIFE_MS): Double =
        times.sumOf { t -> 0.5.pow((now - t).coerceAtLeast(0L).toDouble() / halfLifeMs) }

    /** Union of two launch-time lists, treating near-identical times as one launch. */
    fun mergeLaunches(a: List<Long>, b: List<Long>, windowMs: Long = SAME_LAUNCH_WINDOW_MS): List<Long> {
        val all = (a + b).sorted()
        val out = ArrayList<Long>(all.size)
        for (t in all) if (out.isEmpty() || t - out.last() > windowMs) out.add(t)
        return out
    }

    fun launches(pkg: String, s: UsageSignals): List<Long> =
        mergeLaunches(s.launcherLaunches[pkg].orEmpty(), s.systemLaunches[pkg].orEmpty())

    /**
     * Orders [items]. Opened apps first (by last-opened time, or by decayed launch count), then apps never
     * opened: those in [preferred] in that order, then the rest alphabetically. Ties fall back to last-opened,
     * then label.
     */
    fun <T> order(
        items: List<T>,
        packageOf: (T) -> String,
        labelOf: (T) -> String,
        mode: OrderMode,
        signals: UsageSignals,
        now: Long,
        preferred: List<String> = PREFERRED,
    ): List<T> {
        val last = items.associate { packageOf(it) to lastOpened(packageOf(it), signals) }
        val byLabel = compareBy<T, String>(String.CASE_INSENSITIVE_ORDER) { labelOf(it) }
        val (opened, never) = items.partition { (last[packageOf(it)] ?: 0L) > 0L }
        val openedSorted = when (mode) {
            OrderMode.LAST_OPENED ->
                opened.sortedWith(compareByDescending<T> { last[packageOf(it)] ?: 0L }.then(byLabel))
            OrderMode.MOST_USED -> {
                val score = opened.associate { packageOf(it) to decayedScore(launches(packageOf(it), signals), now) }
                opened.sortedWith(
                    compareByDescending<T> { score[packageOf(it)] ?: 0.0 }
                        .thenByDescending { last[packageOf(it)] ?: 0L }
                        .then(byLabel)
                )
            }
        }
        val rank = { t: T -> preferred.indexOf(packageOf(t)).let { if (it < 0) Int.MAX_VALUE else it } }
        return openedSorted + never.sortedWith(compareBy<T>(rank).then(byLabel))
    }
}
