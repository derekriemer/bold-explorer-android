package com.boldexplorer.shared.navigation

import com.boldexplorer.shared.geo.deltaAngle
import com.boldexplorer.shared.model.HeadingReading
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
 * Heading and target are only ever compared in the same north reference (#146): a stored target
 * carries its [NorthReference], and the live heading is read in that reference. When the needed
 * heading is unavailable (true north before a GPS fix) there is no delta rather than a wrong one.
 *
 * @param reading live compass reading (sensor, never GPS course — the user is physically pointing
 *   the phone at a target, not travelling toward it), carrying both magnetic and true headings.
 * @param selectedReference the reference the user's compass mode displays; used for bearings the
 *   user reads off the compass or types in.
 * @param targetBearingDeg true-north bearing to the current navigation target, consumed by
 *   [alignToTarget].
 * @param trailBearingDeg true-north bearing to the nearest point on the nearest trail, consumed by
 *   [alignToTrail] — a stopgap rejoin aid (#113) that needs no confident matcher candidate.
 */
class AlignmentController(
    scope: CoroutineScope,
    private val reading: StateFlow<HeadingReading?>,
    private val selectedReference: StateFlow<NorthReference>,
    private val targetBearingDeg: StateFlow<Double?>,
    private val trailBearingDeg: StateFlow<Double?>,
    private val outputManager: OutputManager,
) {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _bearing = MutableStateFlow<AlignmentBearing?>(null)
    val bearing: StateFlow<AlignmentBearing?> = _bearing.asStateFlow()

    /**
     * Signed delta between the live compass heading and the alignment target; null when inactive.
     * Eagerly shared so the periodic announcement can read it with no UI collecting.
     */
    val relativeDeg: StateFlow<Double?> =
        combine(reading, _bearing, _active) { reading, bearing, active ->
            val heading = bearing?.let { reading?.headingIn(it.reference) }
            if (active && heading != null) deltaAngle(heading, bearing.deg) else null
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
        if (_bearing.value == null) {
            val reference = displayedReference()
            _bearing.value = AlignmentBearing(reading.value?.headingIn(reference) ?: 0.0, reference)
        }
        _active.value = true
    }

    fun stop() {
        _active.value = false
        _announcing.value = true
    }

    /**
     * The reference the user is actually looking at: the selected compass mode, except that "true
     * north" shows the magnetic heading until a GPS fix lets true north be computed. A bearing taken
     * from the displayed heading must be tagged with what that heading really was.
     */
    private fun displayedReference(): NorthReference =
        if (selectedReference.value == NorthReference.TRUE && reading.value?.trueNorth != null) {
            NorthReference.TRUE
        } else {
            NorthReference.MAGNETIC
        }

    /** Re-seed the alignment target to the current compass heading, in the reference it is shown in. */
    fun resetToCurrentHeading() {
        val reference = displayedReference()
        reading.value?.headingIn(reference)?.let { setBearing(it, reference) }
    }

    /** A bearing the user typed or read off the displayed compass: in the displayed reference. */
    fun setBearing(deg: Double) = setBearing(deg, displayedReference())

    private fun setBearing(
        deg: Double,
        reference: NorthReference,
    ) {
        _bearing.value = AlignmentBearing(((deg % 360) + 360) % 360, reference)
    }

    /** Point alignment at the current navigation target's bearing (computed from coordinates: true). */
    fun alignToTarget() {
        targetBearingDeg.value?.let { setBearing(it, NorthReference.TRUE) }
    }

    /** Point alignment at the nearest point on the nearest trail — the #113 rejoin stopgap. */
    fun alignToTrail() {
        trailBearingDeg.value?.let { setBearing(it, NorthReference.TRUE) }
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
