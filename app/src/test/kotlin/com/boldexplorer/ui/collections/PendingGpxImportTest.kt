package com.boldexplorer.ui.collections

import com.boldexplorer.gpx.GpxParseResult
import com.boldexplorer.gpx.ParsedTrail
import com.boldexplorer.gpx.ParsedWaypoint
import kotlin.test.Test
import kotlin.test.assertEquals

class PendingGpxImportTest {
    private fun wp(n: String) = ParsedWaypoint(n, 1.0, 2.0, null, null)

    private val result =
        GpxParseResult(
            waypoints = listOf(wp("a"), wp("b")),
            trails = listOf(ParsedTrail("t", listOf(wp("1"), wp("2"), wp("3")), isRoute = false)),
        )

    @Test
    fun newCollectionMessageShowsCounts() {
        assertEquals(
            "Import 2 waypoints, 1 trail (3 points) as new collection \"home\"?",
            PendingGpxImport(null, "home", result).message,
        )
    }

    @Test
    fun existingCollectionMessageNamesTarget() {
        assertEquals(
            "Import 2 waypoints, 1 trail (3 points) into existing collection \"home\"?",
            PendingGpxImport(5L, "home", result).message,
        )
    }
}
