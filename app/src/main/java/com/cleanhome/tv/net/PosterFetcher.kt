package com.cleanhome.tv.net

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.cleanhome.tv.core.safely
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads Continue watching thumbnails that apps publish as https links. Each poster is shrunk to card size
 * and kept in a small disk cache, so it is downloaded once. Only cards actually on screen ask for posters.
 */
object PosterFetcher {
    private const val MAX_DOWNLOAD = 8 * 1024 * 1024
    private const val CACHE_LIMIT = 40L * 1024 * 1024
    @Volatile var downloads = 0; private set
    @Volatile var failures = 0; private set

    fun cacheDir(context: Context) = File(context.cacheDir, "posters").apply { mkdirs() }

    fun load(context: Context, url: String, targetWidth: Int): Bitmap? {
        if (!url.startsWith("https://", ignoreCase = true)) return null // plain http is blocked by Android anyway
        val dir = cacheDir(context)
        val file = File(dir, sha1(url) + ".jpg")
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
            safely("poster cache read", null) { decode(file.readBytes(), targetWidth) }?.let { return it }
        }
        val bytes = safely("poster download", null) { download(url) }
        if (bytes == null) { failures++; return null }
        downloads++
        val bmp = decode(bytes, targetWidth) ?: run { failures++; return null }
        safely("poster cache write", Unit) {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeBytes(out.toByteArray())
            tmp.renameTo(file)
            trim(dir)
        }
        return bmp
    }

    private fun download(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 10000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "CleanHome-TV")
            if (c.responseCode !in 200..299) return null
            val buf = ByteArrayOutputStream()
            c.inputStream.use { input ->
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(chunk); if (n < 0) break
                    buf.write(chunk, 0, n)
                    if (buf.size() > MAX_DOWNLOAD) return null
                }
            }
            return buf.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    private fun decode(bytes: ByteArray, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        if (bmp.width <= targetWidth * 1.25) return bmp
        val h = (bmp.height * targetWidth / bmp.width.toFloat()).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bmp, targetWidth, h, true).also { if (it !== bmp) bmp.recycle() }
    }

    private fun trim(dir: File) {
        val files = dir.listFiles()?.filter { it.extension == "jpg" }?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        for (f in files) { total += f.length(); if (total > CACHE_LIMIT) f.delete() }
    }

    fun cacheStats(context: Context): Pair<Int, Long> = safely("poster stats", 0 to 0L) {
        val files = cacheDir(context).listFiles()?.filter { it.extension == "jpg" }.orEmpty()
        files.size to files.sumOf { it.length() }
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
