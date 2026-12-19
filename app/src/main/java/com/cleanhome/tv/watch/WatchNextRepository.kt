package com.cleanhome.tv.watch

import android.content.Context
import android.database.Cursor
import android.media.tv.TvContract
import android.net.Uri
import com.cleanhome.tv.core.safely

object WatchNextRepository {
    private val PROJECTION = arrayOf(
        "_id", "package_name", "title", "episode_title", "season_display_number", "episode_display_number",
        "poster_art_uri", "thumbnail_uri", "intent_uri", "last_playback_position_millis", "duration_millis",
        "watch_next_type", "last_engagement_time_utc_millis", "browsable",
    )

    val uri: Uri get() = TvContract.WatchNextPrograms.CONTENT_URI

    /**
     * Explicit projection and NO selection/sort: TvProvider rejects selections from unprivileged callers.
     * Without ACCESS_ALL_EPG_DATA it only returns rows that apps marked searchable (plus our own).
     * Returns null when the query itself fails (no provider, permission denied).
     */
    fun queryAll(context: Context): List<WatchNextRow>? = safely("watch next query", null) {
        context.contentResolver.query(uri, PROJECTION, null, null, null)?.use { c ->
            val out = ArrayList<WatchNextRow>(c.count)
            while (c.moveToNext()) {
                out += WatchNextRow(
                    id = c.long("_id"),
                    packageName = c.str("package_name") ?: continue,
                    title = c.str("title").orEmpty(),
                    episodeTitle = c.str("episode_title"),
                    seasonNumber = c.str("season_display_number"),
                    episodeNumber = c.str("episode_display_number"),
                    posterUri = c.str("poster_art_uri") ?: c.str("thumbnail_uri"),
                    intentUri = c.str("intent_uri"),
                    positionMs = c.long("last_playback_position_millis"),
                    durationMs = c.long("duration_millis"),
                    watchNextType = c.long("watch_next_type", -1).toInt(),
                    lastEngagementMs = c.long("last_engagement_time_utc_millis"),
                    browsable = c.long("browsable", 1) != 0L,
                )
            }
            out
        }
    }

    /** Package name of every row in preview_program (for diagnostics). Null when the query fails. */
    fun previewPackages(context: Context): List<String>? = safely("preview query", null) {
        context.contentResolver.query(TvContract.PreviewPrograms.CONTENT_URI, arrayOf("package_name"), null, null, null)
            ?.use { c -> buildList { while (c.moveToNext()) add(c.str("package_name") ?: "?") } }
    }

    private fun Cursor.str(col: String): String? {
        val i = getColumnIndex(col)
        return if (i < 0 || isNull(i)) null else getString(i)
    }

    private fun Cursor.long(col: String, default: Long = 0): Long {
        val i = getColumnIndex(col)
        return if (i < 0 || isNull(i)) default else safely("col $col", default) { getLong(i) }
    }
}
