package com.cleanhome.tv.overlay

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class OverlayMode { ALWAYS, SMART }
enum class OverlaySize(val scale: Float) { S(0.8f), M(1f), L(1.25f) }

/**
 * What the chip shows. Equal values mean no redraw. [otherDetail] is the line not currently shown; the chip is sized
 * to fit both so it doesn't change width when they swap.
 */
data class ChipContent(val time: String, val detail: String, val highlight: Boolean, val otherDetail: String)

/** Pure rules for the chip's text, colour and visibility. */
object OverlayLogic {
    /** The session and today lines swap once a minute, on the minute (so the chip redraws at most once a minute). */
    const val SWAP_MS = 60_000L
    const val SMART_DEBOUNCE_MS = 30_000L
    const val PEEK_EVERY_MS = 15 * 60 * 1000L
    const val PEEK_FOR_MS = 10_000L
    const val SHIFT_EVERY_MS = 5 * 60 * 1000L

    fun duration(ms: Long): String {
        val m = (ms / 60_000).coerceAtLeast(0)
        val h = m / 60; val mm = m % 60
        return when { h == 0L -> "${mm}m"; mm == 0L -> "${h}h"; else -> "${h}h ${mm}m" }
    }

    fun clock(now: Long, is24: Boolean, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.getDefault()): String {
        fun fmt(p: String) = SimpleDateFormat(p, locale).apply { timeZone = zone }.format(Date(now))
        return if (is24) fmt("HH:mm") else fmt("h:mm") + " " + fmt("a").uppercase(locale)
    }

    fun sessionOver(sessionMs: Long, thresholdMin: Int) = sessionMs / 60_000 >= thresholdMin
    fun todayOver(todayMs: Long, thresholdMin: Int) = todayMs / 60_000 >= thresholdMin

    fun sessionText(sessionMs: Long) = "Session ${duration(sessionMs)}"
    fun todayText(todayMs: Long) = "Today ${duration(todayMs)}"

    /**
     * Line 2: "Session …" and "Today …" swap once a minute (on the minute). When both read the same, only the session
     * line is shown. Each line turns yellow at its own threshold.
     */
    fun detail(now: Long, sessionMs: Long, todayMs: Long, sessionLimitMin: Int, todayLimitMin: Int): Pair<String, Boolean> {
        val s = duration(sessionMs); val t = duration(todayMs)
        val showToday = s != t && (now / SWAP_MS) % 2 == 1L
        return if (showToday) todayText(todayMs) to todayOver(todayMs, todayLimitMin)
        else sessionText(sessionMs) to sessionOver(sessionMs, sessionLimitMin)
    }

    /**
     * When the service next needs to wake: the next minute boundary, or the end of a Smart-mode peek if one is
     * showing (peeks start on quarter-hour boundaries, which are minute boundaries too).
     */
    fun nextWake(now: Long, peekShowing: Boolean): Long {
        val nextMinute = now - now % 60_000 + 60_000
        if (!peekShowing) return nextMinute
        val peekEnd = now - now % PEEK_EVERY_MS + PEEK_FOR_MS
        return if (peekEnd > now) minOf(peekEnd, nextMinute) else nextMinute
    }

    /**
     * Smart mode: visible while nothing is playing. After 30 s of continuous playback, hidden except for the first
     * 10 seconds of every quarter hour. Always visible once a threshold is crossed.
     */
    fun smartVisible(now: Long, playingSince: Long?, thresholdCrossed: Boolean): Boolean {
        if (thresholdCrossed || playingSince == null || now - playingSince < SMART_DEBOUNCE_MS) return true
        return now % PEEK_EVERY_MS < PEEK_FOR_MS
    }

    /** When Smart mode's debounce ends, so it can be scheduled exactly rather than waiting for the next tick. */
    fun smartHideAt(playingSince: Long?): Long? = playingSince?.plus(SMART_DEBOUNCE_MS)

    /** Small burn-in protection: the chip moves to another of a few positions (in dp, inward only) every 5 minutes. */
    private val SHIFTS = listOf(0 to 0, 4 to 2, 2 to 5, 6 to 1, 3 to 4)
    fun shift(now: Long): Pair<Int, Int> = SHIFTS[((now / SHIFT_EVERY_MS) % SHIFTS.size).toInt()]
}
