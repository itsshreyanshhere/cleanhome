package com.cleanhome.tv.watch

import com.cleanhome.tv.media.MediaEntry

/** A card in the Continue watching row, from either tier. */
data class ContinueItem(
    val key: String,
    val packageName: String,
    val title: String,
    val subtitle: String?,
    /** content://, android.resource:// or file:// URI, or an absolute file path for Tier 2 artwork. */
    val artUri: String?,
    val progress: Float?,
    val intentUri: String?,
    val timestamp: Long,
    val tier: Int,
)

object ContinueMerge {
    fun fromWatchNext(r: WatchNextRow) = ContinueItem(
        key = "wn:${r.id}",
        packageName = r.packageName,
        title = r.title,
        subtitle = listOfNotNull(WatchNextLogic.episodeLine(r), WatchNextLogic.remainingLabel(r))
            .joinToString(" · ").ifEmpty { null },
        artUri = r.posterUri,
        progress = WatchNextLogic.progress(r),
        intentUri = r.intentUri,
        timestamp = r.lastEngagementMs,
        tier = 1,
    )

    fun fromMedia(m: MediaEntry) = ContinueItem(
        key = "ms:${m.key}",
        packageName = m.packageName,
        title = m.title,
        subtitle = null,
        artUri = m.artPath,
        progress = null,
        intentUri = null,
        timestamp = m.lastPlayed,
        tier = 2,
    )

    /**
     * One row sorted by recency. [tier1] must already be in WatchNextLogic order; Tier 2 entries are used only
     * for apps with no Tier 1 rows. The two lists are merged by timestamp (Tier 1 wins ties), which keeps
     * Tier 1's own type ordering intact while interleaving media-session history by recency.
     */
    fun merge(tier1: List<WatchNextRow>, tier2: List<MediaEntry>): List<ContinueItem> {
        val a = tier1.map(::fromWatchNext)
        val covered = tier1.mapTo(HashSet()) { it.packageName }
        val b = tier2.filter { it.packageName !in covered }
            .sortedByDescending { it.lastPlayed }
            .distinctBy { it.key }
            .map(::fromMedia)
        val out = ArrayList<ContinueItem>(a.size + b.size)
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            out += when {
                j >= b.size -> a[i++]
                i >= a.size -> b[j++]
                a[i].timestamp >= b[j].timestamp -> a[i++]
                else -> b[j++]
            }
        }
        return out
    }
}
