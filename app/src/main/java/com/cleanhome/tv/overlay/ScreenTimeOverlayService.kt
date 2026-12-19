package com.cleanhome.tv.overlay

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.time.ZoneId

/**
 * Hosts the screen-time chip over every other app. It is an accessibility service only so it can draw a
 * TYPE_ACCESSIBILITY_OVERLAY window: it asks for no events, can't read window content and doesn't filter keys.
 * The window is neither focusable nor touchable, so it never takes focus or intercepts the remote.
 *
 * Everything runs through [OverlayGuard]: a failure removes the chip and is logged, never crashes the launcher.
 */
class ScreenTimeOverlayService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val clock = { System.currentTimeMillis() }
    private var tracker: ScreenTimeTracker? = null
    private var wm: WindowManager? = null
    private var chip: ChipView? = null
    private var params: WindowManager.LayoutParams? = null
    private var lastCheckpointMinute = -1L
    private var receiverRegistered = false

    private inline fun guard(what: String, block: () -> Unit) =
        OverlayGuard.run(this, what, onFailure = { removeChip() }) { block() }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = guard("screen event") {
            val t = tracker ?: return@guard
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> t.onScreenOn()
                Intent.ACTION_SCREEN_OFF -> { t.onScreenOff(); checkpoint() }
                Intent.ACTION_DREAMING_STARTED -> { t.onDreamStart(); checkpoint() }
                Intent.ACTION_DREAMING_STOPPED -> t.onDreamStop()
            }
            render()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            guard("tick") {
                tracker?.accrue()
                val minute = clock() / 60_000
                if (minute != lastCheckpointMinute) checkpoint()
                render()
            }
            scheduleTick()
        }
    }

    private val reevaluate = Runnable { guard("re-evaluate") { render() } }

    override fun onServiceConnected() {
        super.onServiceConnected()
        guard("connect") {
            OverlaySettings.load(this)
            wm = getSystemService(WindowManager::class.java)
            val on = getSystemService(PowerManager::class.java)?.isInteractive ?: true
            tracker = ScreenTimeStore.load(this)?.let { ScreenTimeTracker.restore(it, clock, ZoneId.systemDefault(), on) }
                ?: ScreenTimeTracker(clock).also { if (on) it.onScreenOn() }
            registerReceiver(screenReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_DREAMING_STARTED); addAction(Intent.ACTION_DREAMING_STOPPED)
            })
            receiverRegistered = true
            OverlayBridge.setListener { handler.post { guard("change") { onBridgeChanged() } } }
            OverlayBridge.resetTodayHandler = { handler.post { guard("reset today") { tracker?.resetToday(); checkpoint(); render() } } }
            OverlayStatus.connected = true
            checkpoint()
            render()
            scheduleTick()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit // asks for none
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        try { checkpoint() } catch (_: Throwable) {}
        handler.removeCallbacksAndMessages(null)
        OverlayBridge.setListener(null)
        OverlayBridge.resetTodayHandler = null
        if (receiverRegistered) try { unregisterReceiver(screenReceiver) } catch (_: Throwable) {}
        receiverRegistered = false
        removeChip()
        OverlayStatus.connected = false
        OverlayStatus.chipVisible = false
    }

    private fun onBridgeChanged() {
        handler.removeCallbacks(reevaluate)
        // Smart mode: hide exactly when 30 s of continuous playback is reached, not at the next 10-second tick.
        OverlayLogic.smartHideAt(OverlayBridge.playingSince)?.let { at ->
            val delay = at - clock()
            if (delay > 0) handler.postDelayed(reevaluate, delay + 20)
        }
        render()
    }

    /** Wakes on the minute (and at the end of a Smart-mode peek); the chip only redraws when its text or visibility changes. */
    private fun scheduleTick() {
        val now = clock()
        val p = OverlaySettings.prefs.value
        val peekShowing = p.mode == OverlayMode.SMART && OverlayBridge.playingSince != null &&
            now % OverlayLogic.PEEK_EVERY_MS < OverlayLogic.PEEK_FOR_MS
        handler.postDelayed(tick, OverlayLogic.nextWake(now, peekShowing) - now + 20)
    }

    private fun checkpoint() {
        val t = tracker ?: return
        ScreenTimeStore.save(this, t.snapshot())
        lastCheckpointMinute = clock() / 60_000
        updateStatus()
    }

    private fun updateStatus() {
        val t = tracker ?: return
        OverlayStatus.sessionMs = t.sessionMs
        OverlayStatus.todayMs = t.todayMs
        OverlayStatus.lastScreenOffAt = t.lastScreenOffAt
        OverlayStatus.lastScreenOnAt = t.lastScreenOnAt
        OverlayStatus.dreaming = t.dreaming
    }

    private fun render() {
        val t = tracker ?: return
        val p = OverlaySettings.prefs.value
        t.accrue()
        updateStatus()
        val now = clock()
        val (detail, highlight) = OverlayLogic.detail(now, t.sessionMs, t.todayMs, p.sessionAmberMin, p.todayAmberMin)
        val crossed = OverlayLogic.sessionOver(t.sessionMs, p.sessionAmberMin) || OverlayLogic.todayOver(t.todayMs, p.todayAmberMin)
        val modeVisible = p.mode == OverlayMode.ALWAYS || OverlayLogic.smartVisible(now, OverlayBridge.playingSince, crossed)
        val visible = p.enabled && !p.disabledByFailures && t.screenOn && !t.dreaming && !OverlayBridge.launcherResumed && modeVisible
        if (!visible) {
            chip?.visibility = View.GONE
            OverlayStatus.chipVisible = false
            return
        }
        val other = if (detail.startsWith("Today")) OverlayLogic.sessionText(t.sessionMs) else OverlayLogic.todayText(t.todayMs)
        val content = ChipContent(OverlayLogic.clock(now, DateFormat.is24HourFormat(this)), detail, highlight, other)
        val view = ensureChip()
        view.update(content, p.size)
        position(now)
        view.visibility = View.VISIBLE
        OverlayStatus.chipVisible = true
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    /** Top-right inside the 5% overscan-safe area (48 × 27 dp at 1080p), nudged a few dp every 5 minutes. */
    private fun position(now: Long) {
        val lp = params ?: return
        val (sx, sy) = OverlayLogic.shift(now)
        val x = dp(SAFE_X_DP + sx); val y = dp(SAFE_Y_DP + sy)
        if (lp.x != x || lp.y != y) {
            lp.x = x; lp.y = y
            chip?.let { wm?.updateViewLayout(it, lp) }
        }
    }

    private fun ensureChip(): ChipView {
        chip?.let { return it }
        val view = ChipView(this) { error -> handler.post { guard("draw") { throw error } } }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(SAFE_X_DP); y = dp(SAFE_Y_DP)
            title = "CleanHome screen time"
        }
        wm?.addView(view, lp)
        chip = view
        params = lp
        return view
    }

    private fun removeChip() {
        val v = chip ?: return
        chip = null
        params = null
        try { wm?.removeViewImmediate(v) } catch (_: Throwable) {}
        OverlayStatus.chipVisible = false
    }

    companion object {
        const val SAFE_X_DP = 48
        const val SAFE_Y_DP = 27
    }
}
