package com.boldexplorer.shared.navigation

import com.boldexplorer.shared.output.OutputEvent
import com.boldexplorer.shared.output.OutputKind
import com.boldexplorer.shared.output.OutputManager
import com.boldexplorer.shared.output.OutputOrigin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AlignmentAnnouncementTest {
    private val reading = MutableStateFlow(noDeclination(90.0))
    private val reference = MutableStateFlow(NorthReference.MAGNETIC)
    private val targetBearing = MutableStateFlow<Double?>(null)
    private val trailBearing = MutableStateFlow<Double?>(null)
    private val outputManager = OutputManager()
    private val events = mutableListOf<OutputEvent>()
    private val interval = AlignmentAnnouncements.INTERVAL_MS

    private fun TestScope.controller(): AlignmentController {
        outputManager.startConsuming(backgroundScope) { events += it }
        return AlignmentController(backgroundScope, reading, reference, targetBearing, trailBearing, outputManager)
    }

    private fun TestScope.settle() = runCurrent()

    private fun TestScope.elapse(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private val speeches get() = events.map { it.speech }

    @Test
    fun announcesByDefault_withoutAnyOptIn() =
        runTest {
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            assertEquals(listOf("30 degrees right"), speeches)
        }

    @Test
    fun repeatsEveryInterval_whenTheReadingChanges() =
        runTest {
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            reading.value = noDeclination(100.0)
            elapse(interval)
            reading.value = noDeclination(118.0)
            elapse(interval)
            assertEquals(listOf("30 degrees right", "20 degrees right", "aligned"), speeches)
        }

    @Test
    fun staysSilent_whenTheReadingHasNotChanged() =
        runTest {
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            elapse(interval * 3)
            assertEquals(1, events.size)
        }

    @Test
    fun staysSilent_untilThereIsAHeading() =
        runTest {
            reading.value = noDeclination(null)
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            elapse(interval * 2)
            assertTrue(events.isEmpty())
            reading.value = noDeclination(90.0)
            elapse(interval)
            assertEquals(listOf("30 degrees right"), speeches)
        }

    @Test
    fun neverAnnounces_whileInactive() =
        runTest {
            val c = controller()
            c.setBearing(120.0)
            elapse(interval * 3)
            assertTrue(events.isEmpty())
        }

    @Test
    fun stopsImmediately_whenAlignmentStops() =
        runTest {
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            c.stop()
            reading.value = noDeclination(10.0)
            elapse(interval * 3)
            assertEquals(1, events.size)
        }

    @Test
    fun keepsAnnouncing_afterTheSurfaceIsDismissedWithKeepRunning() =
        runTest {
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            // Dismissing with KEEP_RUNNING touches nothing in the controller; the timer is its own.
            reading.value = noDeclination(100.0)
            elapse(interval)
            assertEquals(2, events.size)
        }

    @Test
    fun reopeningWhileRunning_doesNotAddATimer() =
        runTest {
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            repeat(3) { c.start() }
            reading.value = noDeclination(100.0)
            elapse(interval)
            assertEquals(2, events.size)
        }

    @Test
    fun twoStartStopCycles_doNotMultiplyTheCadence() =
        runTest {
            val c = controller()
            repeat(2) {
                c.start()
                c.setBearing(120.0)
                settle()
                c.stop()
                settle()
            }
            c.start()
            c.setBearing(120.0)
            events.clear()
            reading.value = noDeclination(100.0)
            settle()
            reading.value = noDeclination(95.0)
            elapse(interval)
            reading.value = noDeclination(90.0)
            elapse(interval)
            // One timer: the immediate reading, then exactly one more per interval. A leftover timer
            // from an earlier cycle would add readings between these.
            assertEquals(listOf("20 degrees right", "25 degrees right", "30 degrees right"), speeches)
        }

    @Test
    fun canBeTurnedOff_andIsRestoredByStopping() =
        runTest {
            val c = controller()
            c.start()
            c.setAnnouncing(false)
            c.setBearing(120.0)
            elapse(interval * 2)
            assertTrue(events.isEmpty())
            c.stop()
            assertTrue(c.announcing.value)
        }

    @Test
    fun periodicReading_isAutomaticSoSilenceModeSuppressesIt() =
        runTest {
            val c = controller()
            c.start()
            c.setBearing(120.0)
            settle()
            val event = events.single()
            assertEquals(OutputKind.ALIGNMENT_DELTA, event.kind)
            assertEquals(OutputOrigin.AUTOMATIC, event.origin)
        }

    @Test
    fun next_isNullForNoReadingOrARepeat() {
        assertNull(AlignmentAnnouncements.next(null, null))
        assertNull(AlignmentAnnouncements.next(30.0, "30 degrees right"))
        assertEquals("30 degrees right", AlignmentAnnouncements.next(30.0, "aligned"))
    }

    @Test
    fun intervalIsFiveSeconds() {
        assertEquals(5, AlignmentAnnouncements.intervalSeconds)
    }
}
