package com.boldexplorer.shared.navigation

import com.boldexplorer.shared.output.OutputManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlignmentControllerTest {
    private val reading = MutableStateFlow(noDeclination(90.0))
    private val reference = MutableStateFlow(NorthReference.MAGNETIC)
    private val targetBearing = MutableStateFlow<Double?>(null)
    private val trailBearing = MutableStateFlow<Double?>(null)

    private fun controller(scope: CoroutineScope) = AlignmentController(scope, reading, reference, targetBearing, trailBearing, OutputManager())

    /** What the dialog does with a dismissal; the policy itself lives in [AlignmentDismissal]. */
    private fun AlignmentController.dismiss(how: AlignmentDismissal) {
        if (how.stopsAlignment) stop()
    }

    private fun TestScope.started(): AlignmentController = controller(backgroundScope).also { it.start() }

    @Test
    fun back_stopsAlignment() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.dismiss(AlignmentDismissal.BACK)
            assertFalse(c.active.value)
        }

    @Test
    fun explicitStop_stopsAlignment() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.dismiss(AlignmentDismissal.STOP)
            assertFalse(c.active.value)
        }

    @Test
    fun keepRunning_leavesAlignmentActive() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.dismiss(AlignmentDismissal.KEEP_RUNNING)
            assertTrue(c.active.value)
        }

    @Test
    fun reopeningAfterKeepRunning_findsTheSameBearingStillActive() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.setBearing(200.0)
            c.dismiss(AlignmentDismissal.KEEP_RUNNING)
            // The screen only calls start() when alignment is not already active.
            assertTrue(c.active.value)
            assertEquals(200.0, c.bearing.value?.deg)
        }

    @Test
    fun reopeningAfterBack_isInactiveUntilStartedAgain() =
        runTest(UnconfinedTestDispatcher()) {
            val c = started()
            c.dismiss(AlignmentDismissal.BACK)
            assertFalse(c.active.value)
            c.start()
            assertTrue(c.active.value)
        }

    @Test
    fun onlyKeepRunningSurvivesDismissal() {
        assertEquals(
            listOf(AlignmentDismissal.KEEP_RUNNING),
            AlignmentDismissal.entries.filterNot { it.stopsAlignment },
        )
    }
}
