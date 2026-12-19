package com.cleanhome.tv.backdrop

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.cleanhome.tv.CleanHomeApp
import com.cleanhome.tv.core.safely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** A decoded backdrop photo with everything the home screen needs to draw it. */
data class Backdrop(
    val name: String,
    val image: ImageBitmap,
    /** Small heavily-blurred copy: glass panes draw their slice of it. */
    val blurred: ImageBitmap,
    val scrimClock: Float,
    val scrimRows: Float,
    val glassTint: Float,
)

/**
 * Photos live in the app's own folder on shared storage, filled with `adb push` (tools/backdrops/sync.sh):
 * /sdcard/Android/data/com.cleanhome.tv/files/backdrops. No storage permission is needed.
 * A new photo is shown on every clock hour and after every TV reboot, shuffled without repeats.
 */
class BackdropRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("backdrop", Context.MODE_PRIVATE)
    private val _backdrop = MutableStateFlow<Backdrop?>(null)
    val backdrop: StateFlow<Backdrop?> = _backdrop
    private val lock = Any()

    val folder: File
        get() = (context.getExternalFilesDir(DIR) ?: File(context.filesDir, DIR)).apply { mkdirs() }

    fun files(): List<String> = safely("list backdrops", emptyList()) {
        folder.listFiles()?.filter { it.isFile && it.extension.lowercase() in EXTS && it.length() > 0 }
            ?.map { it.name }?.sorted().orEmpty()
    }

    fun bootCount(): Int = safely("boot count", -1) { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }

    /**
     * Checks the schedule and the folder; decodes a new photo if it should change. Call off the main thread.
     * [targetW]/[targetH] are the screen's pixel size: photos are decoded at that size, not their full 4K.
     */
    fun refresh(targetW: Int, targetH: Int, forceNext: Boolean = false) = synchronized(lock) {
        val state = load()
        val next = BackdropSchedule.update(
            state, files(), BackdropSchedule.hourSlot(System.currentTimeMillis()), bootCount(), forceNext,
        )
        save(next)
        val current = _backdrop.value
        when {
            next.current == null -> _backdrop.value = null
            current == null || current.name != next.current -> {
                val decoded = decode(File(folder, next.current), targetW, targetH)
                if (decoded != null) _backdrop.value = decoded
                else if (current?.name != next.current) _backdrop.value = null
            }
        }
    }

    private fun decode(file: File, targetW: Int, targetH: Int): Backdrop? = safely("decode backdrop ${file.name}", null) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return@safely null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) sample *= 2
        val big = targetW * targetH > 2_500_000 // a 4K UI: halve memory per photo
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = if (big) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(file.path, opts) ?: return@safely null

        // Small copy for metrics and the glass blur.
        val sw = 192; val sh = (sw * bmp.height / bmp.width.toFloat()).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bmp, sw, sh, true)
        val px = IntArray(sw * sh).also { small.getPixels(it, 0, sw, 0, 0, sw, sh) }
        val m = BackdropMetrics
        val c = m.CLOCK_REGION; val r = m.ROWS_REGION
        val clockLum = m.regionLuminance(px, sw, sh, c[0], c[1], c[2], c[3])
        val rowsLum = m.regionLuminance(px, sw, sh, r[0], r[1], r[2], r[3])
        StackBlur.blur(px, sw, sh, radius = 6)
        val blurred = Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888)
        if (small !== bmp) small.recycle()

        Backdrop(
            name = file.name,
            image = bmp.asImageBitmap(),
            blurred = blurred.asImageBitmap(),
            scrimClock = m.scrim(clockLum),
            scrimRows = m.scrim(rowsLum),
            glassTint = m.glassTint(maxOf(clockLum, rowsLum)),
        )
    }

    private fun load(): BagState = safely("load bag", BagState()) {
        BagState(
            current = prefs.getString("current", null),
            remaining = prefs.getString("remaining", "").orEmpty().split('\n').filter { it.isNotEmpty() },
            shown = prefs.getString("shown", "").orEmpty().split('\n').filter { it.isNotEmpty() },
            hourSlot = prefs.getLong("slot", -1),
            bootCount = prefs.getInt("boot", -1),
        )
    }

    private fun save(s: BagState) = safely("save bag", Unit) {
        prefs.edit().putString("current", s.current).putString("remaining", s.remaining.joinToString("\n"))
            .putString("shown", s.shown.joinToString("\n"))
            .putLong("slot", s.hourSlot).putInt("boot", s.bootCount).apply()
    }

    fun nextChangeAt(now: Long = System.currentTimeMillis()): Long = now + BackdropSchedule.msUntilNextHour(now)

    companion object {
        const val DIR = "backdrops"
        private val EXTS = setOf("jpg", "jpeg", "png", "webp")
    }
}

/**
 * Lets the sync script tell CleanHome the folder changed:
 *   adb shell am broadcast -n com.cleanhome.tv/.backdrop.RescanReceiver --ez next true
 * Protected by android.permission.DUMP, which the adb shell has and ordinary apps cannot get.
 */
class RescanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? CleanHomeApp ?: return
        app.controller.rescanBackdrops(forceNext = intent.getBooleanExtra("next", false))
    }
}
