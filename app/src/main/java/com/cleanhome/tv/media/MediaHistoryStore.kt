package com.cleanhome.tv.media

import android.content.Context
import android.graphics.Bitmap
import com.cleanhome.tv.core.safely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Tier 2 history, persisted as JSON in app storage with artwork as small JPEGs. Shared in-process between the
 * notification listener (writer) and the home screen (reader) through [entries].
 */
object MediaHistoryStore {
    private const val FILE = "media_history.json"
    private const val ART_DIR = "media_art"
    private val lock = Any()
    private var loaded = false
    private val _entries = MutableStateFlow<List<MediaEntry>>(emptyList())
    val entries: StateFlow<List<MediaEntry>> = _entries

    fun load(context: Context): List<MediaEntry> = synchronized(lock) {
        if (!loaded) {
            loaded = true
            val list = safely("media history load", emptyList()) {
                val f = File(context.filesDir, FILE)
                if (f.exists()) fromJson(f.readText()) else emptyList()
            }
            _entries.value = MediaHistoryLogic.prune(list, System.currentTimeMillis())
        }
        _entries.value
    }

    fun record(context: Context, pkg: String, title: String, art: Bitmap?, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            load(context)
            val key = MediaEntry.keyOf(pkg, title)
            val artPath = art?.let { saveArt(context, key, it) }
                ?: _entries.value.firstOrNull { it.key == key }?.artPath
            val next = MediaHistoryLogic.record(_entries.value, MediaEntry(pkg, title, artPath, now), now)
            _entries.value = next
            persist(context, next)
        }
    }

    private fun persist(context: Context, list: List<MediaEntry>) = safely("media history save", Unit) {
        val tmp = File(context.filesDir, "$FILE.tmp")
        tmp.writeText(toJson(list))
        tmp.renameTo(File(context.filesDir, FILE))
        // Remove artwork that no entry references any more.
        val keep = list.mapNotNull { it.artPath }.toSet()
        File(context.filesDir, ART_DIR).listFiles()?.forEach { if (it.absolutePath !in keep) it.delete() }
    }

    private fun saveArt(context: Context, key: String, bmp: Bitmap): String? = safely("save art", null) {
        val dir = File(context.filesDir, ART_DIR).apply { mkdirs() }
        val scaled = if (bmp.width > 480) {
            Bitmap.createScaledBitmap(bmp, 480, (bmp.height * 480f / bmp.width).toInt().coerceAtLeast(1), true)
        } else bmp
        val f = File(dir, sha1(key) + ".jpg")
        f.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        f.absolutePath
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
        .joinToString("") { "%02x".format(it) }

    fun toJson(list: List<MediaEntry>): String = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("pkg", it.packageName).put("title", it.title)
                .put("art", it.artPath ?: JSONObject.NULL).put("t", it.lastPlayed))
        }
    }.toString()

    fun fromJson(s: String): List<MediaEntry> {
        val arr = JSONArray(s)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val pkg = o.optString("pkg").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            MediaEntry(pkg, o.optString("title"), if (o.isNull("art")) null else o.optString("art"), o.optLong("t"))
        }
    }
}
