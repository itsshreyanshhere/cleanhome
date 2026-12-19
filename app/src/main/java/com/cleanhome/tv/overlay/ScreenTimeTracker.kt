package com.cleanhome.tv.overlay

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Persisted form of [ScreenTimeTracker]. */
data class ScreenTimeSnapshot(
    val sessionMs: Long,
    val todayMs: Long,
    /** Epoch day of the 4 AM–4 AM "day" [todayMs] belongs to. */
    val day: Long,
    /** Last moment we know the screen was on and counted (or went off). */
    val lastSeen: Long,
    /** When the screen went off, if it was off when the snapshot was taken. */
    val screenOffAt: Long?,
    val lastScreenOnAt: Long?,
)

/**
 * Screen-on time, pure and clock-injectable so it can be unit tested.
 *
 * - Counts only while the screen is on and the screensaver isn't running, whatever app or input is showing.
 * - A session is continuous use: it ends only once the screen has been off for [SESSION_GAP_MS] or more.
 *   Shorter gaps continue the same session (the gap itself isn't counted).
 * - "Today" is everything counted since 4:00 AM local time; 1 AM still belongs to the previous day.
 */
class ScreenTimeTracker(
    private val clock: () -> Long,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    var sessionMs = 0L; private set
    var todayMs = 0L; private set
    var screenOn = false; private set
    var dreaming = false; private set
    var lastScreenOffAt: Long? = null; private set
    var lastScreenOnAt: Long? = null; private set
    private var day = dayKey(clock())
    private var lastAccrual = clock()
    /** After a restore: when we last knew the TV was in use. Counts as the start of an off gap for the session rule. */
    private var restoredGapFrom: Long? = null

    val counting: Boolean get() = screenOn && !dreaming

    /** Brings the counters up to now. Call before reading them. */
    fun accrue() {
        val now = clock()
        if (counting && now > lastAccrual) add(lastAccrual, now) else roll(now)
        lastAccrual = now
    }

    fun onScreenOn() {
        accrue()
        val now = clock()
        val off = restoredGapFrom ?: lastScreenOffAt
        restoredGapFrom = null
        if (!screenOn && off != null && now - off >= SESSION_GAP_MS) sessionMs = 0
        screenOn = true
        lastScreenOnAt = now
        lastAccrual = now
    }

    fun onScreenOff() {
        accrue()
        if (screenOn) lastScreenOffAt = clock()
        screenOn = false
    }

    /** Screensaver started: counting pauses. It doesn't end the session; only screen-off does. */
    fun onDreamStart() { accrue(); dreaming = true }

    fun onDreamStop() { accrue(); dreaming = false; lastAccrual = clock() }

    fun resetToday() { accrue(); todayMs = 0 }

    fun snapshot(): ScreenTimeSnapshot {
        accrue()
        val now = clock()
        return ScreenTimeSnapshot(
            sessionMs = sessionMs,
            todayMs = todayMs,
            day = day,
            lastSeen = if (screenOn) now else (lastScreenOffAt ?: now),
            screenOffAt = if (screenOn) null else lastScreenOffAt,
            lastScreenOnAt = lastScreenOnAt,
        )
    }

    private fun add(from: Long, to: Long) {
        sessionMs += to - from
        roll(to)
        todayMs += to - maxOf(from, dayStart(day))
    }

    private fun roll(now: Long) {
        val d = dayKey(now)
        if (d != day) { day = d; todayMs = 0 }
    }

    /** The 4 AM-based day [t] belongs to, as an epoch day. */
    fun dayKey(t: Long): Long = Instant.ofEpochMilli(t).atZone(zone).minusHours(DAY_START_HOUR.toLong()).toLocalDate().toEpochDay()

    private fun dayStart(day: Long): Long =
        LocalDate.ofEpochDay(day).atTime(DAY_START_HOUR, 0).atZone(zone).toInstant().toEpochMilli()

    companion object {
        const val SESSION_GAP_MS = 10 * 60 * 1000L
        const val DAY_START_HOUR = 4

        /**
         * Rebuilds a tracker after process death, an app update or a reboot. The time since [ScreenTimeSnapshot.lastSeen]
         * is not counted (we can't know it was in use); with minute checkpoints that loses at most a minute. If that
         * gap is 10 minutes or more, a new session starts.
         */
        fun restore(s: ScreenTimeSnapshot, clock: () -> Long, zone: ZoneId, screenOnNow: Boolean): ScreenTimeTracker =
            ScreenTimeTracker(clock, zone).apply {
                sessionMs = s.sessionMs
                todayMs = s.todayMs
                day = s.day
                lastScreenOffAt = s.screenOffAt
                restoredGapFrom = s.screenOffAt ?: s.lastSeen
                screenOn = false
                lastAccrual = clock()
                roll(clock())
                if (screenOnNow) onScreenOn()
                // A restart isn't a real screen event: keep the last real screen-on time for Diagnostics.
                lastScreenOnAt = s.lastScreenOnAt ?: lastScreenOnAt
            }
    }
}
