package com.cleanhome.seeder

import android.app.Activity
import android.content.ContentValues
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.media.tv.TvContract
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.TextView

/**
 * adb shell am start -n com.cleanhome.seeder.shows/com.cleanhome.seeder.SeedActivity --es action seed|clear
 * adb shell am start -n com.cleanhome.seeder.music/com.cleanhome.seeder.SeedActivity --es action media
 * adb shell am start -n com.cleanhome.seeder.shows/com.cleanhome.seeder.SeedActivity --es action photo --es path /data/local/tmp/x.jpg
 */
class SeedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val label = TextView(this).apply { textSize = 32f; setPadding(96, 96, 96, 96) }
        setContentView(label)
        when (intent.getStringExtra("action")) {
            "seed" -> { clear(); seed(); label.text = "Seeded Watch Next rows"; finishSoon(1500) }
            "clear" -> { clear(); label.text = "Cleared"; finishSoon(1500) }
            "media" -> { label.text = "Playing…"; media(label) }
            // Full-screen photo (e.g. pushed to /data/local/tmp) as a stand-in for bright video behind the overlay.
            "photo" -> setContentView(android.widget.ImageView(this).apply {
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                setImageBitmap(BitmapFactory.decodeFile(intent.getStringExtra("path")))
            })
            else -> label.text = "${getString(R.string.app_name)}: opened " + (intent.getStringExtra("show") ?: "")
        }
    }

    private fun finishSoon(ms: Long) = Handler(Looper.getMainLooper()).postDelayed({ finish() }, ms)

    private fun res(name: String) = "android.resource://$packageName/drawable/$name"

    private fun seed() {
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        fun row(title: String, type: Int, poster: String, engaged: Long, season: String? = null, ep: String? = null,
                epTitle: String? = null, pos: Long = 0, dur: Long = 0) = ContentValues().apply {
            put(TvContract.WatchNextPrograms.COLUMN_TYPE, if (season != null) TvContract.WatchNextPrograms.TYPE_TV_EPISODE else TvContract.WatchNextPrograms.TYPE_MOVIE)
            put(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, type)
            put(TvContract.WatchNextPrograms.COLUMN_TITLE, title)
            season?.let { put(TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER, it) }
            ep?.let { put(TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER, it) }
            epTitle?.let { put(TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE, it) }
            put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI, if (poster == "https") "https://www.gstatic.com/webp/gallery/4.jpg" else res(poster))
            put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, TvContract.WatchNextPrograms.ASPECT_RATIO_16_9)
            put(TvContract.WatchNextPrograms.COLUMN_INTENT_URI,
                "intent:#Intent;component=$packageName/com.cleanhome.seeder.SeedActivity;S.show=${title.replace(" ", "%20")};end")
            put(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, pos)
            put(TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS, dur)
            put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, engaged)
        }
        val rows = listOf(
            row("Night Sky", TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "poster1", now - 2 * hour, "2", "5", "Pole Star", 25 * 60_000L, 45 * 60_000L),
            row("Tide Tables", TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT, "poster2", now - 30 * hour, "1", "3", "Neap", 0, 50 * 60_000L),
            row("Long Way North", TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_WATCHLIST, "poster3", now - 1 * hour),
            // https poster: exercises CleanHome's poster download + disk cache
            row("Open Water", TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "https", now - 3 * hour, "1", "2", "Swell", 40 * 60_000L, 52 * 60_000L),
        )
        rows.forEach { contentResolver.insert(TvContract.WatchNextPrograms.CONTENT_URI, it) }
        Log.i("Seeder", "inserted ${rows.size}")
    }

    private fun clear() {
        contentResolver.delete(TvContract.WatchNextPrograms.CONTENT_URI, null, null)
    }

    private fun media(label: TextView) {
        val session = MediaSession(this, "seeder")
        val art = BitmapFactory.decodeResource(resources, R.drawable.poster4)
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Ocean Drift")
            .putBitmap(MediaMetadata.METADATA_KEY_ART, art)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 240_000).build())
        session.isActive = true
        fun state(s: Int) = session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY_PAUSE).setState(s, 30_000, 1f).build())
        state(PlaybackState.STATE_PLAYING)
        val h = Handler(Looper.getMainLooper())
        h.postDelayed({ state(PlaybackState.STATE_PAUSED); label.text = "Paused" }, 4000)
        h.postDelayed({ session.release(); finish() }, 6000)
    }
}
