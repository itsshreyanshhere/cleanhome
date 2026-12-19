package com.cleanhome.tv.backdrop

import java.util.TimeZone
import kotlin.random.Random

/**
 * Which photo is showing, plus the photos still to come in this cycle (shuffled, no repeats until every
 * photo has been shown). Pure data so it can be unit tested and persisted.
 */
data class BagState(
    val current: String? = null,
    val remaining: List<String> = emptyList(),
    /** Photos already shown in this cycle (including [current]); anything on disk in neither list is new. */
    val shown: List<String> = emptyList(),
    val hourSlot: Long = -1,
    val bootCount: Int = -1,
)

object BackdropSchedule {
    /** Local clock hour since the epoch; changes on the hour. */
    fun hourSlot(nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Long =
        Math.floorDiv(nowMs + tz.getOffset(nowMs), 3_600_000L)

    /** Milliseconds until the next local hour boundary. */
    fun msUntilNextHour(nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Long {
        val local = nowMs + tz.getOffset(nowMs)
        return 3_600_000L - Math.floorMod(local, 3_600_000L)
    }

    /**
     * Reconciles [state] with the photos on disk and decides whether to move on: a new photo is picked when the
     * clock hour changes, when the TV has rebooted, when the current photo was deleted, or when [forceNext].
     * Photos added since the last cycle join the photos still to come; deleted ones drop out.
     */
    fun update(
        state: BagState,
        files: List<String>,
        hourSlot: Long,
        bootCount: Int,
        forceNext: Boolean = false,
        random: Random = Random.Default,
    ): BagState {
        if (files.isEmpty()) return BagState(null, emptyList(), emptyList(), hourSlot, bootCount)
        val onDisk = files.toSet()
        val remaining = state.remaining.filter { it in onDisk }.toMutableList()
        val shown = state.shown.filter { it in onDisk }.toMutableList()
        val known = remaining.toSet() + shown + listOfNotNull(state.current)
        for (added in files.filter { it !in known }) remaining.add(random.nextInt(remaining.size + 1), added)

        val currentValid = state.current != null && state.current in onDisk
        val advance = forceNext || !currentValid || hourSlot != state.hourSlot || bootCount != state.bootCount
        if (!advance) return state.copy(remaining = remaining, shown = shown)

        if (remaining.isEmpty()) { // cycle complete: reshuffle everything
            val fresh = files.shuffled(random).toMutableList()
            // Don't show the same photo twice in a row across cycles.
            if (fresh.size > 1 && fresh.first() == state.current) fresh.add(fresh.removeAt(0))
            remaining.addAll(fresh)
            shown.clear()
        }
        val pick = remaining.removeAt(0)
        shown.add(pick)
        return BagState(pick, remaining, shown, hourSlot, bootCount)
    }
}
