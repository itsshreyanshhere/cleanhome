package com.cleanhome.tv

import com.cleanhome.tv.media.MediaEntry
import com.cleanhome.tv.media.MediaHistoryLogic
import com.cleanhome.tv.media.MediaHistoryStore
import com.cleanhome.tv.watch.ContinueMerge
import com.cleanhome.tv.watch.WatchNextLogic
import com.cleanhome.tv.watch.WatchNextRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueMergeTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun wn(id: Long, pkg: String, type: Int, t: Long) = WatchNextRow(id, pkg, "W$id", watchNextType = type, lastEngagementMs = t)
    private fun ms(pkg: String, title: String, t: Long) = MediaEntry(pkg, title, null, t)

    @Test fun tier2OnlyForAppsWithoutTier1Rows() {
        val t1 = listOf(wn(1, "netflix", 0, now - 100))
        val t2 = listOf(ms("netflix", "Some show", now), ms("jiocinema", "Match", now - 50))
        val out = ContinueMerge.merge(t1, t2)
        assertEquals(listOf("wn:1", "ms:jiocinema|match").sorted(), out.map { it.key }.sorted())
        assertTrue(out.none { it.tier == 2 && it.packageName == "netflix" })
    }

    @Test fun mergedByRecency_keepingTier1Order() {
        // Tier 1 already ordered by type: continue(old) before watchlist(newer).
        val t1 = WatchNextLogic.filterAndSort(listOf(wn(1, "a", 3, now - 10), wn(2, "a", 0, now - 300)))
        val t2 = listOf(ms("b", "B old", now - 500), ms("c", "C new", now - 5))
        assertEquals(listOf("ms:c|c new", "wn:2", "wn:1", "ms:b|b old"), ContinueMerge.merge(t1, t2).map { it.key })
    }

    @Test fun tiesGoToTier1() {
        val out = ContinueMerge.merge(listOf(wn(1, "a", 0, now)), listOf(ms("b", "x", now)))
        assertEquals(listOf(1, 2), out.map { it.tier })
    }

    @Test fun tier2DedupesOnPackageAndTitle() {
        val out = ContinueMerge.merge(emptyList(), listOf(ms("b", "Show", now - 10), ms("b", "show ", now), ms("b", "Other", now - 20)))
        assertEquals(listOf("ms:b|show", "ms:b|other"), out.map { it.key })
        assertEquals(now, out.first().timestamp)
    }

    @Test fun emptyInputs_emptyRow() {
        assertTrue(ContinueMerge.merge(emptyList(), emptyList()).isEmpty())
    }

    @Test fun history_recordReplacesSameShowAndMovesItFirst() {
        var list = emptyList<MediaEntry>()
        list = MediaHistoryLogic.record(list, ms("b", "Show", now - 100), now)
        list = MediaHistoryLogic.record(list, ms("c", "Film", now - 50), now)
        list = MediaHistoryLogic.record(list, ms("b", "SHOW", now), now)
        assertEquals(listOf("b|show", "c|film"), list.map { it.key })
        assertEquals(now, list.first().lastPlayed)
    }

    @Test fun history_keeps20AndExpiresAfter30Days() {
        var list = emptyList<MediaEntry>()
        repeat(25) { i -> list = MediaHistoryLogic.record(list, ms("p$i", "t", now - i * 1000L), now) }
        assertEquals(20, list.size)
        assertEquals("p0|t", list.first().key)
        val withOld = list + ms("old", "x", now - 31 * day) + ms("edge", "x", now - 30 * day)
        val pruned = MediaHistoryLogic.prune(withOld, now)
        assertTrue(pruned.none { it.packageName == "old" })
        assertEquals(20, pruned.size)
        assertTrue(MediaHistoryLogic.prune(listOf(ms("edge", "x", now - 30 * day)), now).isNotEmpty())
    }

    @Test fun history_jsonRoundTrip() {
        val list = listOf(MediaEntry("b", "Show", "/data/art.jpg", now), MediaEntry("c", "", null, now - 1))
        assertEquals(list, MediaHistoryStore.fromJson(MediaHistoryStore.toJson(list)))
    }
}
