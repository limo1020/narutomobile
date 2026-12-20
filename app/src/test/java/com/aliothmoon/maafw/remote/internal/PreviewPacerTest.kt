package com.aliothmoon.maafw.remote.internal

import org.junit.Assert.*
import org.junit.Test

class PreviewPacerTest {
    private var now = 0L
    private val changes = mutableListOf<Int>()
    private val pacer = PreviewPacer({ now }, { changes += it })

    @Test fun quietPeriodAndImmediateRecovery() {
        pacer.surface(true)
        pacer.task(true, "team_dash")
        now = 3999
        pacer.tick()
        assertTrue(changes.isEmpty())
        now++
        repeat(100) { pacer.tick() }
        assertEquals(listOf(8), changes)
        pacer.interaction()
        repeat(50) { now += 700; pacer.interaction(); pacer.tick() }
        assertEquals(listOf(8, 20), changes)
        now += 4000
        pacer.tick()
        pacer.task(false, "")
        assertEquals(listOf(8, 20, 8, 20), changes)
    }

    @Test fun noDisplayOrDisabledMeansNoChanges() {
        pacer.task(true, "test")
        now += 5500
        pacer.tick()
        pacer.task(false, "test")
        pacer.surface(true)
        now += 9000
        pacer.tick()
        assertTrue(changes.isEmpty())
    }

    @Test fun mapActivitiesAlwaysRunAtBaseline() {
        pacer.surface(true)
        for (entry in listOf("sky_ground", "stronghold")) {
            pacer.task(true, "normal")
            now += 4500
            pacer.tick()
            pacer.task(true, entry)
            now += 90_000
            pacer.tick()
        }
        assertEquals(listOf(8, 20, 8, 20), changes)
    }

    @Test fun hiddenPreviewReturnsToBaselineAndDoesNotWake() {
        pacer.surface(true)
        pacer.task(true, "test")
        now = 6000
        pacer.tick()
        pacer.surface(false)
        now = 60_000
        pacer.interaction()
        pacer.tick()
        pacer.surface(true)
        pacer.tick()
        assertEquals(listOf(8, 20), changes)
    }
}
