package com.cleanhome.tv.media

/** A remembered media session: which app played what, when it last paused/stopped. */
data class MediaEntry(
    val packageName: String,
    val title: String,
    val artPath: String?,
    val lastPlayed: Long,
) {
    val key: String get() = keyOf(packageName, title)

    companion object {
        fun keyOf(pkg: String, title: String) = pkg + "|" + title.trim().lowercase()
    }
}

object MediaHistoryLogic {
    const val MAX_ENTRIES = 20
    const val EXPIRY_MS = 30L * 24 * 60 * 60 * 1000

    /** Adds [entry], replacing any entry with the same package + title, then prunes. */
    fun record(existing: List<MediaEntry>, entry: MediaEntry, now: Long): List<MediaEntry> =
        prune(listOf(entry) + existing.filterNot { it.key == entry.key }, now)

    /** Drops expired entries, dedupes on package + title (newest wins), keeps the newest [MAX_ENTRIES]. */
    fun prune(entries: List<MediaEntry>, now: Long): List<MediaEntry> =
        entries.filter { now - it.lastPlayed <= EXPIRY_MS }
            .sortedByDescending { it.lastPlayed }
            .distinctBy { it.key }
            .take(MAX_ENTRIES)
}
