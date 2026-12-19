package com.cleanhome.tv

import com.cleanhome.tv.backdrop.BackdropMetrics
import com.cleanhome.tv.backdrop.BackdropSchedule
import com.cleanhome.tv.backdrop.BagState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone
import kotlin.random.Random

class BackdropTest {
    private val files = (1..10).map { "%02d.jpg".format(it) }
    private val rnd = Random(42)

    @Test fun firstRun_picksAPhoto() {
        val s = BackdropSchedule.update(BagState(), files, hourSlot = 100, bootCount = 5, random = rnd)
        assertTrue(s.current in files)
        assertEquals(9, s.remaining.size)
    }

    @Test fun sameHourSameBoot_keepsPhoto() {
        val s1 = BackdropSchedule.update(BagState(), files, 100, 5, random = rnd)
        val s2 = BackdropSchedule.update(s1, files, 100, 5, random = rnd)
        assertEquals(s1.current, s2.current)
        assertEquals(s1.remaining, s2.remaining)
    }

    @Test fun newHourOrReboot_changesPhoto() {
        val s1 = BackdropSchedule.update(BagState(), files, 100, 5, random = rnd)
        assertNotEquals(s1.current, BackdropSchedule.update(s1, files, 101, 5, random = rnd).current)
        assertNotEquals(s1.current, BackdropSchedule.update(s1, files, 100, 6, random = rnd).current)
    }

    @Test fun everyPhotoOncePerCycle_andNoBackToBackRepeatAcrossCycles() {
        var s = BagState()
        val shown = mutableListOf<String>()
        for (h in 0 until 30) { s = BackdropSchedule.update(s, files, h.toLong(), 1, random = rnd); shown += s.current!! }
        for (cycle in 0 until 3) assertEquals(files.toSet(), shown.subList(cycle * 10, cycle * 10 + 10).toSet())
        for (i in 1 until shown.size) assertNotEquals(shown[i - 1], shown[i])
    }

    @Test fun deletedCurrentPhoto_movesOnImmediately() {
        val s1 = BackdropSchedule.update(BagState(), files, 100, 5, random = rnd)
        val s2 = BackdropSchedule.update(s1, files - s1.current!!, 100, 5, random = rnd)
        assertTrue(s2.current != s1.current && s2.current in files)
    }

    @Test fun addedPhotos_joinThisCycle_deletedOnesLeave() {
        val s1 = BackdropSchedule.update(BagState(), files, 100, 5, random = rnd)
        val gone = s1.remaining.first()
        val now = files - gone + "11.jpg"
        val s2 = BackdropSchedule.update(s1, now, 100, 5, random = rnd)
        assertEquals(s1.current, s2.current)
        assertTrue("11.jpg" in s2.remaining)
        assertTrue(gone !in s2.remaining)
    }

    @Test fun emptyFolder_noPhoto() {
        val s = BackdropSchedule.update(BagState("01.jpg", listOf("02.jpg"), listOf("01.jpg"), 1, 1), emptyList(), 2, 1)
        assertNull(s.current)
    }

    @Test fun forceNext_advances() {
        val s1 = BackdropSchedule.update(BagState(), files, 100, 5, random = rnd)
        assertNotEquals(s1.current, BackdropSchedule.update(s1, files, 100, 5, forceNext = true, random = rnd).current)
    }

    @Test fun hourSlotFollowsLocalTime() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val t = 1_800_000_000_000L
        assertEquals(BackdropSchedule.hourSlot(t, ist) + 1, BackdropSchedule.hourSlot(t + BackdropSchedule.msUntilNextHour(t, ist), ist))
        assertTrue(BackdropSchedule.msUntilNextHour(t, ist) in 1..3_600_000L)
    }

    @Test fun legibilityFormulas_matchPreparePy() {
        assertEquals(0.0, BackdropMetrics.luminance(0xFF000000.toInt()), 1e-9)
        assertEquals(1.0, BackdropMetrics.luminance(0xFFFFFFFF.toInt()), 1e-9)
        // Same numbers prepare.py reported for photo 04: clock luminance 0.33 -> vignette 0.48 (rounded)
        assertEquals(0.20f, BackdropMetrics.scrim(0.0), 1e-6f)
        assertEquals(0.62f, BackdropMetrics.scrim(1.0), 1e-6f)
        assertEquals(0.477f, BackdropMetrics.scrim(0.33), 1e-3f)
        assertEquals(0f, BackdropMetrics.glassTint(0.05), 1e-6f)
        assertEquals(0.42f, BackdropMetrics.glassTint(0.9), 1e-6f)
        assertEquals(0.322f, BackdropMetrics.glassTint(0.33), 1e-3f)
    }
}
