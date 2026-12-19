package com.cleanhome.tv.watch

/** One row of TvContract.WatchNextPrograms, as plain data. */
data class WatchNextRow(
    val id: Long,
    val packageName: String,
    val title: String,
    val episodeTitle: String? = null,
    val seasonNumber: String? = null,
    val episodeNumber: String? = null,
    val posterUri: String? = null,
    val intentUri: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val watchNextType: Int = TYPE_CONTINUE,
    val lastEngagementMs: Long = 0,
    val browsable: Boolean = true,
) {
    companion object {
        // TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_*
        const val TYPE_CONTINUE = 0
        const val TYPE_NEXT = 1
        const val TYPE_NEW = 2
        const val TYPE_WATCHLIST = 3
    }
}

object WatchNextLogic {
    fun typeRank(type: Int): Int = when (type) {
        WatchNextRow.TYPE_CONTINUE -> 0
        WatchNextRow.TYPE_NEXT -> 1
        WatchNextRow.TYPE_NEW -> 2
        WatchNextRow.TYPE_WATCHLIST -> 3
        else -> 4
    }

    /** Browsable rows only, ordered by watch-next type (continue, next, new, watchlist), then most recent engagement. */
    fun filterAndSort(rows: List<WatchNextRow>): List<WatchNextRow> =
        rows.filter { it.browsable && (it.title.isNotBlank() || !it.posterUri.isNullOrBlank()) }
            .sortedWith(compareBy<WatchNextRow> { typeRank(it.watchNextType) }.thenByDescending { it.lastEngagementMs })

    /** "S2 E5 · The Episode", "E5", "The Episode" or null. */
    fun episodeLine(row: WatchNextRow): String? {
        val s = row.seasonNumber?.trim().orEmpty()
        val e = row.episodeNumber?.trim().orEmpty()
        val numbers = listOfNotNull(s.takeIf { it.isNotEmpty() }?.let { "S$it" }, e.takeIf { it.isNotEmpty() }?.let { "E$it" })
            .joinToString(" ")
        val title = row.episodeTitle?.trim().orEmpty()
        return listOf(numbers, title).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { null }
    }

    /** "23 min left", "1 h 12 min left", "1 h left"; null when unknown or under a minute remains. */
    fun remainingLabel(row: WatchNextRow): String? {
        if (row.durationMs <= 0 || row.positionMs <= 0) return null
        val rem = row.durationMs - row.positionMs
        if (rem < 60_000) return null
        val mins = ((rem + 59_999) / 60_000).toInt()
        val h = mins / 60; val m = mins % 60
        return when {
            h == 0 -> "$m min left"
            m == 0 -> "$h h left"
            else -> "$h h $m min left"
        }
    }

    /** Fraction watched, or null when position or duration is unknown. */
    fun progress(row: WatchNextRow): Float? =
        if (row.durationMs > 0 && row.positionMs > 0) (row.positionMs.toFloat() / row.durationMs).coerceIn(0f, 1f) else null
}
