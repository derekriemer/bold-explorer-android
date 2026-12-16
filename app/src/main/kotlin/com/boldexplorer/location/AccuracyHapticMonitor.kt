package com.boldexplorer.location

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

enum class HapticPulse { ACCEPTED, DISCARDED }

/**
 * Debug-only diagnostic for the #23 freeze investigation: a haptic heartbeat. Every [tickMs],
 * pulses once if at least one raw fix was accepted since the last tick, or three quick pulses if at
 * least one was discarded (discard wins). Silent if no raw fix arrived.
 *
 * Lifecycle (#54): it only collects [rawFixes] and ticks while it holds a [LocationSubscriberRegistry]
 * entry ([ID]). Disabling, or the registry revoking everything (app removed from recents), cancels
 * both the collection and the ticker.
 */
class AccuracyHapticController(
    private val rawFixes: Flow<RawFixEvent?>,
    private val registry: LocationSubscriberRegistry,
    private val sink: (HapticPulse) -> Unit,
    scope: CoroutineScope,
    private val tickMs: Long = TICK_MS,
) {
    val enabled: StateFlow<Boolean> =
        registry
            .isActive(ID)
            .stateIn(scope, SharingStarted.Eagerly, false)

    init {
        scope.launch {
            registry.isActive(ID).distinctUntilChanged().collectLatest { on -> if (on) runHeartbeat() }
        }
    }

    fun setEnabled(value: Boolean) = if (value) registry.acquire(ID) else registry.release(ID)

    private suspend fun runHeartbeat() =
        coroutineScope {
            var sawAccepted = false
            var sawDiscarded = false
            // drop(1): the router's StateFlow replays the last (stale) fix on subscription.
            launch {
                rawFixes.drop(1).collect { fix ->
                    if (fix == null) return@collect
                    if (fix.accepted) sawAccepted = true else sawDiscarded = true
                }
            }
            while (true) {
                delay(tickMs)
                val discarded = sawDiscarded
                val accepted = sawAccepted
                sawDiscarded = false
                sawAccepted = false
                when {
                    discarded -> sink(HapticPulse.DISCARDED)
                    accepted -> sink(HapticPulse.ACCEPTED)
                }
            }
        }

    companion object {
        const val ID = "accuracy-haptics"
        const val TICK_MS = 5_000L
    }
}

/** Android wiring for [AccuracyHapticController]. */
@Singleton
class AccuracyHapticMonitor
    @Inject
    constructor(
        locationRouter: LocationProviderRouter,
        registry: LocationSubscriberRegistry,
        @ApplicationContext context: Context,
    ) {
        private val vibrator = context.getSystemService(Vibrator::class.java)
        private val controller =
            AccuracyHapticController(
                rawFixes = locationRouter.lastRawFix,
                registry = registry,
                sink = { pulse ->
                    vibrator?.vibrate(if (pulse == HapticPulse.DISCARDED) DISCARDED_PATTERN else ACCEPTED_PATTERN)
                },
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            )

        val enabled: StateFlow<Boolean> = controller.enabled

        fun setEnabled(value: Boolean) = controller.setEnabled(value)

        private companion object {
            val ACCEPTED_PATTERN: VibrationEffect = VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE)

            // 3 quick pulses: off, on, off, on, off, on.
            val DISCARDED_PATTERN: VibrationEffect =
                VibrationEffect.createWaveform(longArrayOf(0L, 50L, 60L, 50L, 60L, 50L), -1)
        }
    }
