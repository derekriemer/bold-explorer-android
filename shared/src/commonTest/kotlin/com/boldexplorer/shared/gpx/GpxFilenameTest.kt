package com.boldexplorer.shared.gpx

import kotlin.test.Test
import kotlin.test.assertEquals

class GpxFilenameTest {
    @Test
    fun usesCollectionName() = assertEquals("Wonderland Hill.gpx", GpxFilename.forName("Wonderland Hill", "x"))

    @Test
    fun replacesInvalidCharacters() = assertEquals("a_b_c_d.gpx", GpxFilename.forName("a/b\\c:d", "x"))

    @Test
    fun trimsAndStripsTrailingDots() = assertEquals("Hill.gpx", GpxFilename.forName("  Hill.. ", "x"))

    @Test
    fun blankFallsBack() = assertEquals("collection-7.gpx", GpxFilename.forName("  / ", "collection-7"))

    @Test
    fun emptyUsesFallback() = assertEquals("collection-7.gpx", GpxFilename.forName("", "collection-7"))

    @Test
    fun controlCharsReplaced() = assertEquals("a_b.gpx", GpxFilename.forName("a\nb", "x"))
}
