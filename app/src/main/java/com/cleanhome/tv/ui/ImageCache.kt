package com.cleanhome.tv.ui

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.net.PosterFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File

/** A loaded image; [bitmap] null means "loaded, nothing available" (cached so we don't retry every frame). */
data class Img(val bitmap: ImageBitmap?, val isBanner: Boolean = false)

/**
 * Memory cache for banners, icons and artwork. All decoding happens on a small IO pool, never on the main
 * thread. https poster art is downloaded once and kept in a small disk cache (PosterFetcher).
 */
object ImageCache {
    private val cache = object : LruCache<String, Img>(maxKb()) {
        override fun sizeOf(key: String, value: Img): Int =
            (value.bitmap?.let { it.width * it.height * 4 / 1024 } ?: 0).coerceAtLeast(1)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(4)

    private fun maxKb(): Int = (Runtime.getRuntime().maxMemory() / 1024 / 6).toInt().coerceAtMost(64 * 1024)

    fun peek(key: String): Img? = cache.get(key)

    suspend fun load(key: String, loader: () -> Img): Img {
        cache.get(key)?.let { return it }
        return withContext(io) {
            cache.get(key) ?: safely("image $key", Img(null)) { loader() }.also { cache.put(key, it) }
        }
    }

    fun invalidatePackage(pkg: String) {
        cache.snapshot().keys.filter { it.contains(pkg) }.forEach { cache.remove(it) }
    }

    fun clear() = cache.evictAll()

    // ---- loaders ----

    /** TV banner when the activity or app has one, else the launcher icon. */
    fun appVisual(context: Context, component: ComponentName): Img {
        val pm = context.packageManager
        val ai = pm.getActivityInfo(component, 0)
        val banner = safely("banner", null) { ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm) }
        if (banner != null) return Img(drawableToBitmap(banner, 320, 180).asImageBitmap(), isBanner = true)
        val icon = ai.loadIcon(pm)
        return Img(drawableToBitmap(icon, 144, 144).asImageBitmap(), isBanner = false)
    }

    /** Banner/icon for a bare package: its TV launch activity if it has one, else the application itself. */
    fun packageVisual(context: Context, pkg: String): Img {
        val pm = context.packageManager
        val launch = safely("launch component", null) { (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))?.component }
        if (launch != null) return appVisual(context, launch)
        val banner = safely("app banner", null) { pm.getApplicationBanner(pkg) }
        if (banner != null) return Img(drawableToBitmap(banner, 320, 180).asImageBitmap(), isBanner = true)
        return appIcon(context, pkg)
    }

    fun appIcon(context: Context, pkg: String): Img {
        val icon = context.packageManager.getApplicationIcon(pkg)
        return Img(drawableToBitmap(icon, 96, 96).asImageBitmap())
    }

    /** content://, android.resource://, file:// URIs or absolute paths, downsampled to ~[targetWidth]. */
    fun art(context: Context, uriOrPath: String, targetWidth: Int = 480): Img {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val open: () -> java.io.InputStream? = when {
            uriOrPath.startsWith("/") -> ({ File(uriOrPath).inputStream() })
            else -> {
                val uri = Uri.parse(uriOrPath)
                when (uri.scheme?.lowercase()) {
                    "content", "android.resource", "file" -> ({ context.contentResolver.openInputStream(uri) })
                    "https", "http" -> return Img(PosterFetcher.load(context, uriOrPath, targetWidth)?.asImageBitmap())
                    else -> return Img(null)
                }
            }
        }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
        val bmp = open()?.use { BitmapFactory.decodeStream(it, null, opts) }
        return Img(bmp?.asImageBitmap())
    }

    private fun drawableToBitmap(d: Drawable, maxW: Int, maxH: Int): Bitmap {
        val iw = d.intrinsicWidth.takeIf { it > 0 } ?: maxW
        val ih = d.intrinsicHeight.takeIf { it > 0 } ?: maxH
        val scale = minOf(maxW.toFloat() / iw, maxH.toFloat() / ih, 1f).let { if (it <= 0f) 1f else it }
        return d.toBitmap((iw * scale).toInt().coerceAtLeast(1), (ih * scale).toInt().coerceAtLeast(1))
    }
}

/** Loads (or reuses) an image for [key] off the main thread. Returns null while loading. */
@Composable
fun rememberImg(key: String?, loader: (Context) -> Img): Img? {
    val context = LocalContext.current
    return produceState(initialValue = key?.let { ImageCache.peek(it) }, key) {
        if (key != null && value == null) value = ImageCache.load(key) { loader(context) }
    }.value
}
