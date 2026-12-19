package com.cleanhome.tv.overlay

import android.content.Context
import android.content.SharedPreferences
import com.cleanhome.tv.core.safely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class OverlayPrefs(
    val enabled: Boolean = true,
    val size: OverlaySize = OverlaySize.M,
    val mode: OverlayMode = OverlayMode.ALWAYS,
    /** The session line turns yellow at this many minutes. */
    val sessionAmberMin: Int = 60,
    /** The today line turns yellow at this many minutes. */
    val todayAmberMin: Int = 120,
    /** Set after 2 failures in 5 minutes; cleared when the overlay is switched back on in options. */
    val disabledByFailures: Boolean = false,
)

/** Overlay options, in SharedPreferences like the rest of CleanHome. Shared in-process by the options screen and the service. */
object OverlaySettings {
    private const val PREFS = "overlay"
    val SESSION_CHOICES = listOf(30, 45, 60, 90, 120, 150, 180)
    val TODAY_CHOICES = listOf(60, 120, 180, 240, 300, 360)

    private val _prefs = MutableStateFlow(OverlayPrefs())
    val prefs: StateFlow<OverlayPrefs> = _prefs
    private var loaded = false

    fun prefs(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): OverlayPrefs {
        if (!loaded) {
            loaded = true
            _prefs.value = safely("overlay prefs", OverlayPrefs()) {
                val p = prefs(context)
                OverlayPrefs(
                    enabled = p.getBoolean("enabled", true),
                    size = OverlaySize.valueOf(p.getString("size", "M")!!),
                    mode = OverlayMode.valueOf(p.getString("mode", "ALWAYS")!!),
                    sessionAmberMin = p.getInt("session_amber", 60),
                    todayAmberMin = p.getInt("today_amber", 120),
                    disabledByFailures = p.getBoolean("disabled_by_failures", false),
                )
            }
        }
        return _prefs.value
    }

    fun update(context: Context, change: (OverlayPrefs) -> OverlayPrefs) = safely("overlay prefs save", Unit) {
        val next = change(load(context))
        prefs(context).edit()
            .putBoolean("enabled", next.enabled).putString("size", next.size.name).putString("mode", next.mode.name)
            .putInt("session_amber", next.sessionAmberMin).putInt("today_amber", next.todayAmberMin)
            .putBoolean("disabled_by_failures", next.disabledByFailures)
            .apply()
        _prefs.value = next
        OverlayBridge.notifyChanged()
    }

    /** Turning the overlay on from options also clears a failure shutdown. */
    fun setEnabled(context: Context, on: Boolean) = update(context) { it.copy(enabled = on, disabledByFailures = if (on) false else it.disabledByFailures) }

    fun next(choices: List<Int>, current: Int): Int = choices.firstOrNull { it > current } ?: choices.first()
}
