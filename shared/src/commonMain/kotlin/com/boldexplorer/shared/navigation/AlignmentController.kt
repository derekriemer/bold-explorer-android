package com.boldexplorer.shared.navigation

import com.boldexplorer.shared.geo.deltaAngle
import com.boldexplorer.shared.output.OutputCategory
import com.boldexplorer.shared.output.OutputEvent
import com.boldexplorer.shared.output.OutputKind
import com.boldexplorer.shared.output.OutputManager
import com.boldexplorer.shared.output.OutputOrigin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Owns bearing-alignment state and the math/speech around it, extracted from [GpsViewModel] so that
 * class stays a coordinator rather than a god object.
 *
 * The controller is intentionally **audio-agnostic**: starting/stopping the directional-beacon
 * session stays in the ViewModel because it depends on navigation state (alignment shares the audio
 * session with active navigation). This class owns only whether alignment is *active*, the *target
 * bearing*, and the signed *delta* to the live compass heading.
 *
 * @param headingDeg live compass heading (sensor, never GPS course — the user is physically pointing
 *   the phone at a target, not travelling toward it).
 * @param targetBearingDeg bearing to the current navigation target, consumed by [alignToTarget].
 * @param trailBearingDeg bearing to the nearest point on the nearest trail, consumed by
 *   [alignToTrail] — a stopgap rejoin aid (#113) that needs no confident matcher candidate.
 */
class AlignmentController(
    scope: CoroutineScope,
    private val headingDeg: StateFlow<Double?>,
    private val targetBearingDeg: StateFlow<Double?>,
    private val trailBearingDeg: StateFlow<Double?>,
    private val outputManager: OutputManager,
) {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _bearingDeg = MutableStateFlow<Double?>(null)
    val bearingDeg: StateFlow<Double?> = _bearingDeg.asStateFlow()

    /**
     * Signed delta between the live compass heading and the alignment target; null when inactive.
     * Eagerly shared so the periodic announcement can read it with no UI collecting.
     */
    val relativeDeg: StateFlow<Double?> =
        combine(headingDeg, _bearingDeg, _active) { heading, bearing, active ->
            if (active && heading != null && bearing != null) {
                deltaAngle(heading, bearing)
            } else {
                null
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _announcing = MutableStateFlow(true)

    /**
     * Whether the periodic readout ([AlignmentAnnouncements.INTERVAL_MS]) is on. On by default for
     * every alignment; the user may turn it off, and stopping alignment restores the default.
     */
    val announcing: StateFlow<Boolean> = _announcing.asStateFlow()

    init {
        // The controller, not any dialog, owns the timer. collectLatest cancels the previous loop
        // whenever the condition flips, so there is never more than one — however often a surface
        // opens, closes or is recreated.
        scope.launch {
            combine(_active, _announcing) { active, announcing -> active && announcing }
                .distinctUntilChanged()
                .collectLatest { running -> if (running) announceLoop() }
        }
    }

    private suspend fun announceLoop() {
        var lastSpoken: String? = null
        while (true) {
            AlignmentAnnouncements.next(relativeDeg.value, lastSpoken)?.let { speech ->
                lastSpoken = speech
                outputManager.emit(
                    OutputEvent(
                        kind = OutputKind.ALIGNMENT_DELTA,
                        category = OutputCategory.ALIGNMENT,
                        // Unsolicited, so absolute silence suppresses it; "Read alignment now" is the
                        // USER_REQUESTED path that still answers during silence.
                        origin = OutputOrigin.AUTOMATIC,
                        speech = speech,
                        context = mapOf("periodic" to true),
                    ),
                )
            }
            delay(AlignmentAnnouncements.INTERVAL_MS)
        }
    }

    fun setAnnouncing(enabled: Boolean) {
        _announcing.value = enabled
    }

    /**
     * Activate alignment, seeding the target bearing from the current heading when unset.
     *
     * Order matters here: keep whatever bearing is already set (e.g. just set by [alignToTarget]
     * or a prior session) and only fall back to the live heading if there is none yet. The reverse
     * order previously clobbered a bearing set immediately beforehand — see [alignToTarget]'s
     * caller in GpsViewModel, which calls this right after setting the target bearing.
     */
    fun start() {
        _bearingDeg.value = _bearingDeg.value ?: headingDeg.value ?: 0.0
        _active.value = true
    }

    fun stop() {
        _active.value = false
        _announcing.value = true
    }

    /** Re-seed the alignment target to the current compass heading. */
    fun resetToCurrentHeading() {
        headingDeg.value?.let { setBearing(it) }
    }

    fun setBearing(deg: Double) {
        _bearingDeg.value = ((deg % 360) + 360) % 360
    }

    /** Point alignment at the current navigation target's bearing. */
    fun alignToTarget() {
        targetBearingDeg.value?.let { setBearing(it) }
    }

    /** Point alignment at the nearest point on the nearest trail — the #113 rejoin stopgap. */
    fun alignToTrail() {
        trailBearingDeg.value?.let { setBearing(it) }
    }

    /** Speak the current alignment delta on demand (e.g. the modal's "Read alignment now" action). */
    fun speakDelta() {
        if (!_active.value) return
        val delta = relativeDeg.value ?: return
        outputManager.emit(
            OutputEvent(
                kind = OutputKind.ALIGNMENT_DELTA,
                category = OutputCategory.ALIGNMENT,
                // User explicitly requested this reading — distinct from AUTOMATIC guidance, so a
                // future silence-mode policy can suppress automatic chatter without silencing this.
                origin = OutputOrigin.USER_REQUESTED,
                speech = BearingComputer.toAlignmentRelative(delta),
            ),
        )
    }
}
