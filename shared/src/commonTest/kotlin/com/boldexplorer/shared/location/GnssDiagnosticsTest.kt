package com.boldexplorer.shared.location

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GnssDiagnosticsTest {
    @Test
    fun summarizesUsedSatellitesOnly() {
        val d =
            GnssDiagnostics.summarize(
                1_000L,
                listOf(
                    SatelliteInfo("GPS", 40f, true),
                    SatelliteInfo("GPS", 30f, true),
                    SatelliteInfo("GALILEO", 20f, true),
                    SatelliteInfo("GPS", 10f, false),
                ),
            )
        assertEquals(4, d.visible)
        assertEquals(3, d.usedInFix)
        assertEquals(30f, d.meanCn0UsedDbHz)
        assertEquals(20f, d.minCn0UsedDbHz)
        assertEquals(40f, d.maxCn0UsedDbHz)
        assertEquals(mapOf("GPS" to 2, "GALILEO" to 1), d.usedByConstellation)
        assertEquals("used=3/4, cn0 mean=30.0 min=20.0 max=40.0 dBHz, constellations=GALILEO=1,GPS=2", d.describe())
    }

    @Test
    fun unmeasuredCn0IsExcluded() {
        val d = GnssDiagnostics.summarize(0L, listOf(SatelliteInfo("GPS", 0f, true)))
        assertNull(d.meanCn0UsedDbHz)
        assertEquals("used=1/1, cn0=n/a, constellations=GPS=1", d.describe())
    }

    @Test
    fun emptyInput() {
        val d = GnssDiagnostics.summarize(0L, emptyList())
        assertEquals(0, d.visible)
        assertEquals("used=0/0, cn0=n/a, constellations=none", d.describe())
    }
}
