package com.cleanhome.tv.system

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import com.cleanhome.tv.core.safely

/** One TV input as shown in the Inputs shelf. */
data class TvInputItem(
    val id: String,
    val label: String,
    val isTuner: Boolean,
    /** TvInputInfo.TYPE_* */
    val type: Int,
    /** TvInputManager.INPUT_STATE_* */
    val state: Int,
    val pkg: String,
    /** Shown under tuners instead of a connection state ("Antenna & cable", or the providing app). */
    val tunerSource: String? = null,
) {
    val connected get() = state == TvInputManager.INPUT_STATE_CONNECTED
    val standby get() = state == TvInputManager.INPUT_STATE_CONNECTED_STANDBY
}

/** An input as the TV reports it, before filtering. */
data class RawInput(
    val id: String, val label: String, val passthrough: Boolean, val type: Int, val state: Int,
    val pkg: String, val system: Boolean,
)

object InputFilter {
    const val LIVE_TV = "Live TV"

    /**
     * Keeps passthrough ports, and merges tuners from the same package as the ports (the TV's hardware input
     * service) into a single "Live TV" item. With no ports at all, system tuners are used instead.
     * App-provided inputs are dropped.
     */
    fun hardwareOnly(inputs: List<RawInput>): List<TvInputItem> {
        val ports = inputs.filter { it.passthrough }
        val hardwarePkgs = ports.map { it.pkg }.toSet()
        val tuners = inputs.filter { !it.passthrough && (if (hardwarePkgs.isEmpty()) it.system else it.pkg in hardwarePkgs) }
        val out = ports.map { TvInputItem(it.id, it.label, false, it.type, it.state, it.pkg) }.toMutableList()
        if (tuners.isNotEmpty()) {
            // Prefer the digital tuner as the one to open; any of them leads into the same live TV app.
            val main = tuners.firstOrNull { it.id.contains("TunerInputService") } ?: tuners.first()
            out += TvInputItem(main.id, LIVE_TV, true, TvInputInfo.TYPE_TUNER, TvInputManager.INPUT_STATE_CONNECTED, main.pkg, "Antenna & cable")
        }
        return out
    }
}

/** Fixed order so the remote's muscle memory holds: tuners, then HDMI 1, 2, 3..., then other ports. */
object InputOrdering {
    fun typeRank(type: Int): Int = when (type) {
        TvInputInfo.TYPE_TUNER -> 0
        TvInputInfo.TYPE_HDMI -> 1
        TvInputInfo.TYPE_COMPONENT -> 2
        TvInputInfo.TYPE_COMPOSITE -> 3
        TvInputInfo.TYPE_SVIDEO -> 4
        TvInputInfo.TYPE_SCART -> 5
        TvInputInfo.TYPE_VGA -> 6
        TvInputInfo.TYPE_DVI -> 7
        TvInputInfo.TYPE_DISPLAY_PORT -> 8
        else -> 9
    }

    /** "HDMI 2" before "HDMI 10". */
    private val natural = Comparator<String> { a, b ->
        val ra = Regex("\\d+|\\D+").findAll(a.lowercase()).map { it.value }.toList()
        val rb = Regex("\\d+|\\D+").findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(ra.size, rb.size)) {
            val x = ra[i]; val y = rb[i]
            val c = if (x[0].isDigit() && y[0].isDigit()) (x.toBigInteger().compareTo(y.toBigInteger())) else x.compareTo(y)
            if (c != 0) return@Comparator c
        }
        ra.size - rb.size
    }

    fun sort(items: List<TvInputItem>): List<TvInputItem> =
        items.sortedWith(compareBy<TvInputItem> { if (it.isTuner) 0 else 1 }.thenBy { typeRank(it.type) }.thenComparing({ it.label }, natural))
}

object Inputs {
    /**
     * The TV's own inputs only: HDMI/AV ports, plus every antenna/cable/satellite tuner merged into one "Live TV"
     * chip. Inputs that apps register for themselves (e.g. Google Play Movies, ZEE5 previews) are left out.
     */
    fun query(context: Context): List<TvInputItem> = safely("tv inputs", emptyList()) {
        val tim = context.getSystemService(TvInputManager::class.java) ?: return@safely emptyList()
        val all = tim.tvInputList.filter { !safely("hidden", false) { it.isHidden(context) } }
        val raw = all.map { info ->
            RawInput(
                id = info.id,
                label = safely("label", info.id) {
                    info.loadCustomLabel(context)?.toString()?.takeIf { it.isNotBlank() } ?: info.loadLabel(context).toString()
                },
                passthrough = info.isPassthroughInput,
                type = info.type,
                state = safely("state", TvInputManager.INPUT_STATE_CONNECTED) { tim.getInputState(info.id) },
                pkg = info.serviceInfo.packageName,
                system = info.serviceInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            )
        }
        InputOrdering.sort(InputFilter.hardwareOnly(raw))
    }

    /** Switches the TV to [item]. Passthrough uses the standard channel URI; tuners open the live TV app. */
    fun open(context: Context, item: TvInputItem) {
        val tries = buildList {
            if (!item.isTuner) add(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(item.id)))
            else {
                add(Intent(Intent.ACTION_VIEW, TvContract.buildChannelsUriForInput(item.id)))
                context.packageManager.getLeanbackLaunchIntentForPackage(item.pkg)?.let(::add)
                liveTvApp(context)?.let(::add)
            }
        }
        for (i in tries) if (SystemActions.start(context, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) return
        SystemActions.start(context, Intent("com.cleanhome.tv.NONE"), "Couldn't switch to ${item.label}")
    }

    /** The system TV app: whatever handles the passthrough channel URI. */
    private fun liveTvApp(context: Context): Intent? = safely("live tv app", null) {
        val probe = Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput("probe"))
        val pkg = context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            ?: return@safely null
        context.packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: context.packageManager.getLaunchIntentForPackage(pkg)
    }

    fun stateLabel(item: TvInputItem): String = when {
        item.isTuner -> item.tunerSource ?: "Live channels"
        item.connected -> "Connected"
        // Some TVs (this Haier/MediaTek one) report every idle HDMI port as "standby", plugged in or not.
        item.standby -> "No signal"
        else -> "Not connected"
    }
}
