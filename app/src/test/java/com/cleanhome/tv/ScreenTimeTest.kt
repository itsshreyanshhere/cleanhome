package com.cleanhome.tv

import com.cleanhome.tv.overlay.OverlayGuard
import com.cleanhome.tv.overlay.OverlayLogic
import com.cleanhome.tv.overlay.ScreenTimeTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

class ScreenTimeTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private var now = at(2026, 12, 16, 10, 0)
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(zone).toInstant().toEpochMilli()
    private fun tracker() = ScreenTimeTracker({ now }, zone)
    private fun min(ms: Long) = ms / 60_000

    @Test fun nineMinuteGap_continuesSession() {
        val t = tracker(); t.onScreenOn()
        now = at(2026, 12, 16, 10, 30); t.onScreenOff()
        now = at(2026, 12, 16, 10, 39); t.onScreenOn()
        now = at(2026, 12, 16, 10, 50); t.accrue()
        assertEquals(41, min(t.sessionMs)) // 30 + 11; the 9-minute gap itself isn't counted
        assertEquals(41, min(t.todayMs))
    }

    @Test fun elevenMinuteGap_startsNewSession() {
        val t = tracker(); t.onScreenOn()
        now = at(2026, 12, 16, 10, 30); t.onScreenOff()
        now = at(2026, 12, 16, 10, 41); t.onScreenOn()
        now = at(2026, 12, 16, 10, 50); t.accrue()
        assertEquals(9, min(t.sessionMs))
        assertEquals(39, min(t.todayMs))
    }

    @Test fun sessionCrossing4am_keepsSession_resetsToday() {
        now = at(2026, 12, 17, 3, 0)
        val t = tracker(); t.onScreenOn()
        now = at(2026, 12, 17, 5, 0); t.accrue()
        assertEquals(120, min(t.sessionMs))
        assertEquals(60, min(t.todayMs)) // only 4:00–5:00 belongs to the new day
    }

    @Test fun oneAm_belongsToPreviousDay() {
        val t = tracker()
        assertEquals(t.dayKey(at(2026, 12, 16, 22, 0)), t.dayKey(at(2026, 12, 17, 1, 0)))
        assertEquals(t.dayKey(at(2026, 12, 16, 22, 0)), t.dayKey(at(2026, 12, 17, 3, 59)))
        assertEquals(t.dayKey(at(2026, 12, 16, 22, 0)) + 1, t.dayKey(at(2026, 12, 17, 4, 0)))
        now = at(2026, 12, 16, 23, 0)
        val u = tracker(); u.onScreenOn()
        now = at(2026, 12, 17, 1, 0); u.accrue()
        assertEquals(120, min(u.todayMs)) // 23:00–01:00 is all "today"
    }

    @Test fun screensaver_pausesCounting_withoutEndingSession() {
        val t = tracker(); t.onScreenOn()
        now = at(2026, 12, 16, 10, 20); t.onDreamStart()
        now = at(2026, 12, 16, 10, 50); t.accrue()
        assertEquals(20, min(t.sessionMs))
        t.onDreamStop()
        now = at(2026, 12, 16, 11, 0); t.accrue()
        assertEquals(30, min(t.sessionMs))
        assertEquals(30, min(t.todayMs))
    }

    private val evenMinute = 1_800_000_000_000L - 1_800_000_000_000L % 120_000 // an even minute: session slot

    @Test fun alternation_everyMinute_andEqualValuesShowSessionOnly() {
        val s = 90 * 60_000L; val d = 190 * 60_000L
        assertEquals("Session 1h 30m", OverlayLogic.detail(evenMinute, s, d, 999, 999).first)
        assertEquals("Session 1h 30m", OverlayLogic.detail(evenMinute + 59_000, s, d, 999, 999).first) // same minute
        assertEquals("Today 3h 10m", OverlayLogic.detail(evenMinute + 60_000, s, d, 999, 999).first)
        assertEquals("Session 1h 30m", OverlayLogic.detail(evenMinute + 120_000, s, d, 999, 999).first)
        // Equal (e.g. the first session of the day): session line only, in both slots.
        assertEquals("Session 45m", OverlayLogic.detail(evenMinute, 45 * 60_000L, 45 * 60_000L, 999, 999).first)
        assertEquals("Session 45m", OverlayLogic.detail(evenMinute + 60_000, 45 * 60_000L, 45 * 60_000L, 999, 999).first)
    }

    @Test fun thresholds_turnEachLineYellow_defaultsOneAndTwoHours() {
        val p = com.cleanhome.tv.overlay.OverlayPrefs()
        assertEquals(60, p.sessionAmberMin); assertEquals(120, p.todayAmberMin)
        assertFalse(OverlayLogic.detail(evenMinute, 59 * 60_000L, 200 * 60_000L, 60, 120).second)
        assertTrue(OverlayLogic.detail(evenMinute, 60 * 60_000L, 200 * 60_000L, 60, 120).second)
        assertFalse(OverlayLogic.detail(evenMinute + 60_000, 30 * 60_000L, 119 * 60_000L, 60, 120).second)
        assertTrue(OverlayLogic.detail(evenMinute + 60_000, 30 * 60_000L, 120 * 60_000L, 60, 120).second)
        // Still configurable
        assertTrue(OverlayLogic.detail(evenMinute, 45 * 60_000L, 300 * 60_000L, 45, 360).second)
    }

    @Test fun wakesOnTheMinute_andAtTheEndOfAPeek() {
        val quarter = 1_800_000_000_000L - 1_800_000_000_000L % OverlayLogic.PEEK_EVERY_MS
        assertEquals(quarter + 60_000, OverlayLogic.nextWake(quarter + 25_000, peekShowing = false))
        assertEquals(quarter + 10_000, OverlayLogic.nextWake(quarter + 3_000, peekShowing = true))
        assertEquals(quarter + 120_000, OverlayLogic.nextWake(quarter + 61_000, peekShowing = false))
    }

    @Test fun smartMode_thirtySecondDebounce_peeks_andThresholdOverride() {
        val start = 1_800_000_000_000L - 1_800_000_000_000L % OverlayLogic.PEEK_EVERY_MS + 60_000 // 1 min into a quarter hour
        assertTrue(OverlayLogic.smartVisible(start + 5_000, null, false))          // nothing playing
        assertTrue(OverlayLogic.smartVisible(start + 29_000, start, false))        // 29 s of playback: still visible
        assertFalse(OverlayLogic.smartVisible(start + 31_000, start, false))       // 31 s: hidden
        val nextQuarter = start - 60_000 + OverlayLogic.PEEK_EVERY_MS
        assertTrue(OverlayLogic.smartVisible(nextQuarter + 5_000, start, false))   // 10-second peek
        assertFalse(OverlayLogic.smartVisible(nextQuarter + 11_000, start, false))
        assertTrue(OverlayLogic.smartVisible(start + 31_000, start, true))         // limit passed: stays visible
        assertEquals(start + 30_000, OverlayLogic.smartHideAt(start))
    }

    @Test fun restoreAfterProcessDeath_losesAtMostAMinute() {
        val t = tracker(); t.onScreenOn()
        now = at(2026, 12, 16, 10, 30); val snap = t.snapshot()   // the minute checkpoint
        now = at(2026, 12, 16, 10, 30, 50)                        // process dies 50 s later
        now = at(2026, 12, 16, 10, 31)                            // and is back a few seconds after that
        val r = ScreenTimeTracker.restore(snap, { now }, zone, screenOnNow = true)
        now = at(2026, 12, 16, 10, 40); r.accrue()
        assertEquals(39, min(r.sessionMs)) // 30 restored + 9; under a minute lost
        assertEquals(39, min(r.todayMs))
    }

    @Test fun restoreAfterLongGapOrNextDay() {
        val t = tracker(); t.onScreenOn()
        now = at(2026, 12, 16, 10, 30); val snap = t.snapshot()
        now = at(2026, 12, 16, 10, 45)  // 15 min later, e.g. after a reboot
        val r = ScreenTimeTracker.restore(snap, { now }, zone, screenOnNow = true)
        assertEquals(0, min(r.sessionMs)); assertEquals(30, min(r.todayMs))
        now = at(2026, 12, 17, 9, 0)    // next morning
        val n = ScreenTimeTracker.restore(snap, { now }, zone, screenOnNow = true)
        assertEquals(0, min(n.todayMs)); assertEquals(0, min(n.sessionMs))
    }

    @Test fun resetToday_keepsSession() {
        val t = tracker(); t.onScreenOn()
        now = at(2026, 12, 16, 11, 0); t.resetToday()
        now = at(2026, 12, 16, 11, 10); t.accrue()
        assertEquals(70, min(t.sessionMs)); assertEquals(10, min(t.todayMs))
    }

    @Test fun formatting() {
        assertEquals("0m", OverlayLogic.duration(30_000))
        assertEquals("45m", OverlayLogic.duration(45 * 60_000L))
        assertEquals("2h", OverlayLogic.duration(120 * 60_000L))
        assertEquals("3h 10m", OverlayLogic.duration(190 * 60_000L))
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val t = at(2026, 12, 17, 1, 4)
        assertEquals("1:04 AM", OverlayLogic.clock(t, is24 = false, zone = tz, locale = Locale.US))
        assertEquals("01:04", OverlayLogic.clock(t, is24 = true, zone = tz, locale = Locale.US))
    }

    @Test fun failureGuard_twoInFiveMinutesSwitchesOff() {
        val n = 1_800_000_000_000L
        assertFalse(OverlayGuard.shouldDisable(listOf(n), n))
        assertTrue(OverlayGuard.shouldDisable(listOf(n - 4 * 60_000L, n), n))
        assertFalse(OverlayGuard.shouldDisable(listOf(n - 6 * 60_000L, n), n))
    }

    @Test fun chipShiftsEveryFiveMinutes_inwardOnly() {
        val base = 1_800_000_000_000L - 1_800_000_000_000L % (5 * OverlayLogic.SHIFT_EVERY_MS)
        val positions = (0 until 5).map { OverlayLogic.shift(base + it * OverlayLogic.SHIFT_EVERY_MS) }
        assertEquals(5, positions.toSet().size)
        assertTrue(positions.all { (x, y) -> x >= 0 && y >= 0 })
        assertEquals(positions[0], OverlayLogic.shift(base + 4 * 60_000L)) // same within the 5 minutes
    }
}
