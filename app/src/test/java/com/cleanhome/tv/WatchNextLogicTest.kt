package com.cleanhome.tv

import com.cleanhome.tv.watch.WatchNextLogic
import com.cleanhome.tv.watch.WatchNextRow
import com.cleanhome.tv.watch.WatchNextRow.Companion.TYPE_CONTINUE
import com.cleanhome.tv.watch.WatchNextRow.Companion.TYPE_NEW
import com.cleanhome.tv.watch.WatchNextRow.Companion.TYPE_NEXT
import com.cleanhome.tv.watch.WatchNextRow.Companion.TYPE_WATCHLIST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchNextLogicTest {
    private fun row(id: Long, type: Int, engaged: Long, browsable: Boolean = true, title: String = "T$id", poster: String? = null) =
        WatchNextRow(id = id, packageName = "p", title = title, watchNextType = type, lastEngagementMs = engaged, browsable = browsable, posterUri = poster)

    @Test fun dropsNonBrowsableRows() {
        val out = WatchNextLogic.filterAndSort(listOf(row(1, TYPE_CONTINUE, 10), row(2, TYPE_CONTINUE, 20, browsable = false)))
        assertEquals(listOf(1L), out.map { it.id })
    }

    @Test fun dropsRowsWithNeitherTitleNorArt() {
        val out = WatchNextLogic.filterAndSort(listOf(row(1, TYPE_NEXT, 1, title = " "), row(2, TYPE_NEXT, 1, title = "", poster = "content://x")))
        assertEquals(listOf(2L), out.map { it.id })
    }

    @Test fun ordersByTypeThenEngagementDescending() {
        val rows = listOf(
            row(1, TYPE_WATCHLIST, 900), row(2, TYPE_NEW, 800), row(3, TYPE_NEXT, 100),
            row(4, TYPE_CONTINUE, 50), row(5, TYPE_CONTINUE, 70), row(6, TYPE_NEXT, 300), row(7, 99, 999),
        )
        assertEquals(listOf(5L, 4L, 6L, 3L, 2L, 1L, 7L), WatchNextLogic.filterAndSort(rows).map { it.id })
    }

    @Test fun episodeLineFormats() {
        val base = row(1, TYPE_CONTINUE, 0)
        assertEquals("S2 E5 · Pole Star", WatchNextLogic.episodeLine(base.copy(seasonNumber = "2", episodeNumber = "5", episodeTitle = "Pole Star")))
        assertEquals("E5", WatchNextLogic.episodeLine(base.copy(episodeNumber = "5")))
        assertEquals("Pilot", WatchNextLogic.episodeLine(base.copy(episodeTitle = "Pilot")))
        assertNull(WatchNextLogic.episodeLine(base))
    }

    @Test fun progressFromPositionAndDuration() {
        val base = row(1, TYPE_CONTINUE, 0)
        assertEquals(0.5f, WatchNextLogic.progress(base.copy(positionMs = 30, durationMs = 60))!!, 1e-6f)
        assertEquals(1f, WatchNextLogic.progress(base.copy(positionMs = 90, durationMs = 60))!!, 1e-6f)
        assertNull(WatchNextLogic.progress(base.copy(positionMs = 30, durationMs = 0)))
        assertNull(WatchNextLogic.progress(base.copy(positionMs = 0, durationMs = 60)))
    }
}
