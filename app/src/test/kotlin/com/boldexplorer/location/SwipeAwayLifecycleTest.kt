package com.boldexplorer.location

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SwipeAwayLifecycleTest {
    private class FakePlayback : BeaconPlayback {
        var running = false

        override fun start(inputs: BeaconAudioInputs) {
            running = true
        }

        override fun stop() {
            running = false
        }
    }

    private fun inputs() =
        BeaconAudioInputs(
            MutableStateFlow(null),
            MutableStateFlow(null),
            MutableStateFlow(false),
            MutableStateFlow(true),
            MutableStateFlow(null),
            MutableStateFlow(null),
            MutableStateFlow(null),
        )

    private fun fix(accepted: Boolean) = RawFixEvent(0L, 5f, "gps", accepted, 0)

    @Test
    fun swipeAway_navigationInactive_isNoOpAndStaysIdle() {
        val session = GpsBackgroundSession(FakePlayback(), LocationSubscriberRegistry())
        session.endAllSessions()
        assertFalse(session.state.value.needsForegroundService)
    }

    @Test
    fun swipeAway_navigationActive_stopsBeaconsAndClearsModes() {
        val playback = FakePlayback()
        val session = GpsBackgroundSession(playback, LocationSubscriberRegistry())
        session.onServiceStarted()
        session.setModeActive(GpsBackgroundMode.TrailFollow, true)
        session.startBeaconNavigation(inputs())
        assertTrue(playback.running)
        session.endAllSessions()
        assertFalse(playback.running)
        assertFalse(session.state.value.needsForegroundService)
        assertFalse(session.state.value.beaconPlaybackActive)
    }

    @Test
    fun swipeAway_recordingActive_clearsAutoRecord() {
        val session = GpsBackgroundSession(FakePlayback(), LocationSubscriberRegistry())
        session.setModeActive(GpsBackgroundMode.AutoRecord, true)
        session.endAllSessions()
        assertEquals(emptySet(), session.state.value.activeModes)
    }

    @Test
    fun swipeAway_debugHapticsActive_stopsBuzzing() =
        runTest {
            val registry = LocationSubscriberRegistry()
            val fixes = MutableStateFlow<RawFixEvent?>(null)
            val pulses = mutableListOf<HapticPulse>()
            val controller =
                AccuracyHapticController(fixes, registry, { pulses += it }, TestScope(testScheduler).backgroundScope, 100L)
            val session = GpsBackgroundSession(FakePlayback(), registry)

            controller.setEnabled(true)
            runCurrent()
            fixes.value = fix(accepted = true)
            advanceTimeBy(101)
            assertEquals(listOf(HapticPulse.ACCEPTED), pulses)

            session.endAllSessions()
            runCurrent()
            assertFalse(controller.enabled.value)
            fixes.value = fix(accepted = false)
            advanceTimeBy(1_000)
            assertEquals(1, pulses.size)
        }

    @Test
    fun haptics_discardWinsAndDisableStops() =
        runTest {
            val registry = LocationSubscriberRegistry()
            val fixes = MutableStateFlow<RawFixEvent?>(null)
            val pulses = mutableListOf<HapticPulse>()
            val controller =
                AccuracyHapticController(fixes, registry, { pulses += it }, TestScope(testScheduler).backgroundScope, 100L)
            controller.setEnabled(true)
            runCurrent()
            fixes.value = fix(true)
            runCurrent()
            fixes.value = fix(false)
            advanceTimeBy(101)
            assertEquals(listOf(HapticPulse.DISCARDED), pulses)
            controller.setEnabled(false)
            runCurrent()
            fixes.value = fix(true)
            advanceTimeBy(1_000)
            assertEquals(1, pulses.size)
        }

    @Test
    fun endAllSessions_emitsEndedModesForUiTeardown() =
        runTest {
            val session = GpsBackgroundSession(FakePlayback(), LocationSubscriberRegistry())
            val received = mutableListOf<SessionsEnded>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { session.sessionsEnded.collect { received += it } }
            session.setModeActive(GpsBackgroundMode.AutoRecord, true)
            session.startAlignment(inputs())
            session.endAllSessions()
            assertEquals(setOf(GpsBackgroundMode.AutoRecord), received.single().modes)
            assertTrue(received.single().alignmentWasActive)
            session.endAllSessions() // idle: nothing to tear down, no event
            assertEquals(1, received.size)
            job.cancel()
        }
}
