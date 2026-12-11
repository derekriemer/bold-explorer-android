package com.boldexplorer.shared.navigation

import com.boldexplorer.shared.output.OutputManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** #146: heading and target must be compared in the same north reference. */
class AlignmentReferenceTest {
    // True north is 10 degrees east of magnetic, so a magnetic heading of 100 is a true heading of 110.
    private val reading = MutableStateFlow<com.boldexplorer.shared.model.HeadingReading?>(withDeclination(100.0, 10.0))
    private val selected = MutableStateFlow(NorthReference.MAGNETIC)
    private val targetBearing = MutableStateFlow<Double?>(130.0)
    private val trailBearing = MutableStateFlow<Double?>(null)

    private fun controller(scope: CoroutineScope) = AlignmentController(scope, reading, selected, targetBearing, trailBearing, OutputManager())

    private fun TestScope.started(): AlignmentController = controller(backgroundScope).also { it.start() }

    @Test
    fun alignToTarget_inMagneticMode_isNotOffByTheDeclination() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.alignToTarget()
            // True bearing 130 against the true heading 110, not the magnetic heading 100.
            assertEquals(20.0, c.relativeDeg.value)
        }

    @Test
    fun alignToTarget_agreesInBothCompassModes() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.alignToTarget()
            val magnetic = c.relativeDeg.value
            selected.value = NorthReference.TRUE
            assertEquals(magnetic, c.relativeDeg.value)
        }

    @Test
    fun alignToTarget_hasNoDeltaUntilTrueNorthIsKnown() =
        runTest(UnconfinedTestDispatcher()) {
            reading.value = withDeclination(100.0, 10.0, hasFix = false)
            val c = started()
            c.alignToTarget()
            // Never a silent magnetic-versus-true comparison.
            assertNull(c.relativeDeg.value)
            reading.value = withDeclination(100.0, 10.0)
            assertEquals(20.0, c.relativeDeg.value)
        }

    @Test
    fun alignToTarget_isStoredAsTrue() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.alignToTarget()
            assertEquals(AlignmentBearing(130.0, NorthReference.TRUE), c.bearing.value)
        }

    @Test
    fun alignToTrail_isStoredAsTrue() =
        runTest(UnconfinedTestDispatcher()) {
            trailBearing.value = 45.0
            val c = started()
            c.alignToTrail()
            assertEquals(AlignmentBearing(45.0, NorthReference.TRUE), c.bearing.value)
        }

    @Test
    fun alignToCompassHeading_isAlignedInEitherMode() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.resetToCurrentHeading()
            assertEquals(AlignmentBearing(100.0, NorthReference.MAGNETIC), c.bearing.value)
            assertEquals(0.0, c.relativeDeg.value)

            selected.value = NorthReference.TRUE
            c.resetToCurrentHeading()
            assertEquals(AlignmentBearing(110.0, NorthReference.TRUE), c.bearing.value)
            assertEquals(0.0, c.relativeDeg.value)
        }

    @Test
    fun trueNorthMode_withoutAFix_tagsTheBearingWithTheMagneticHeadingItIsShowing() =
        runTest(UnconfinedTestDispatcher()) {
            reading.value = withDeclination(100.0, 10.0, hasFix = false)
            selected.value = NorthReference.TRUE
            val c = started()
            c.resetToCurrentHeading()
            assertEquals(AlignmentBearing(100.0, NorthReference.MAGNETIC), c.bearing.value)
            assertEquals(0.0, c.relativeDeg.value)
        }

    @Test
    fun aStoredBearing_isNotReinterpretedWhenTheCompassModeChanges() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.setBearing(130.0) // typed while the magnetic compass is shown
            assertEquals(30.0, c.relativeDeg.value) // 130 against magnetic 100
            selected.value = NorthReference.TRUE
            assertEquals(30.0, c.relativeDeg.value)
            assertEquals(NorthReference.MAGNETIC, c.bearing.value?.reference)
        }

    @Test
    fun startSeedsFromTheDisplayedHeading() =
        runTest(UnconfinedTestDispatcher()) {
            selected.value = NorthReference.TRUE
            val c = started()
            assertEquals(AlignmentBearing(110.0, NorthReference.TRUE), c.bearing.value)
        }
}
