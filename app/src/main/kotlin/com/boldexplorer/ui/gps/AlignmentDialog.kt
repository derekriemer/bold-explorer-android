package com.boldexplorer.ui.gps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.boldexplorer.audio.LiveRegionAnnouncement
import com.boldexplorer.shared.navigation.AlignmentAnnouncements
import com.boldexplorer.shared.navigation.AlignmentDismissal
import com.boldexplorer.shared.navigation.BearingComputer
import com.boldexplorer.shared.navigation.NorthReference

/**
 * Modal that owns all bearing-alignment controls, replacing the inline alignment row on the GPS
 * screen. TalkBack reads the delta once when focus lands on it (ordinary contentDescription, no live
 * region — so it never spams as the compass drifts). While alignment is active the controller also
 * reads it every [AlignmentAnnouncements.intervalSeconds] seconds through the output pipeline, by
 * default; this dialog only shows and toggles that, it owns no timer. "Read alignment now" gives a
 * one-shot.
 *
 * Back, the back gesture and an outside tap stop alignment (see [AlignmentDismissal]); only the
 * explicit "Keep running" button leaves it active.
 */
@Composable
fun AlignmentDialog(
    state: GpsUiState,
    announcement: LiveRegionAnnouncement,
    onAction: (GpsAction) -> Unit,
    onDismiss: () -> Unit,
) {
    var showBearingInput by remember { mutableStateOf(false) }
    var bearingInput by remember { mutableStateOf("") }
    var bearingInputError by remember { mutableStateOf(false) }

    fun dismiss(how: AlignmentDismissal) {
        if (how.stopsAlignment) onAction(GpsAction.StopAlignment)
        onDismiss()
    }

    val headingCardinal = state.headingDeg?.let { BearingComputer.toCardinal(it) } ?: "—"
    val headingDegText = state.headingDeg?.let { "${"%.0f".format(it)}°" } ?: "—"
    val alignmentBearing = state.alignmentBearing
    val targetBearingText =
        "%.0f° ${alignmentBearing?.reference?.label ?: NorthReference.MAGNETIC.label}".format(alignmentBearing?.deg ?: 0.0)
    val deltaText =
        state.alignmentRelativeDeg?.let { BearingComputer.toAlignmentRelative(it) }
            ?: if (alignmentBearing?.reference == NorthReference.TRUE) {
                // A true-north target can't be compared with a magnetic heading; wait rather than guess.
                "Waiting for a GPS fix to find true north"
            } else {
                "Waiting for compass…"
            }

    val autoRead = state.alignmentAnnouncing
    val intervalSeconds = AlignmentAnnouncements.intervalSeconds
    val startAutoReadLabel = "Automatically read alignment every $intervalSeconds seconds"
    val stopAutoReadLabel = "Stop automatic alignment readout"

    val deltaActions =
        listOfNotNull(
            CustomAccessibilityAction("Read alignment now") {
                onAction(GpsAction.SpeakAlignmentDelta)
                true
            },
            if (autoRead) {
                CustomAccessibilityAction(stopAutoReadLabel) {
                    onAction(GpsAction.SetAlignmentAnnouncing(false))
                    true
                }
            } else {
                CustomAccessibilityAction(startAutoReadLabel) {
                    onAction(GpsAction.SetAlignmentAnnouncing(true))
                    true
                }
            },
            CustomAccessibilityAction("Align to compass heading") {
                onAction(GpsAction.ResetAlignment)
                true
            },
            CustomAccessibilityAction("Align to target") {
                onAction(GpsAction.AlignToTarget)
                true
            },
            if (state.trailLost && state.trailBearingDeg != null) {
                CustomAccessibilityAction("Align to trail") {
                    onAction(GpsAction.AlignToTrail)
                    true
                }
            } else {
                null
            },
            CustomAccessibilityAction("Stop alignment") {
                dismiss(AlignmentDismissal.STOP)
                true
            },
        )

    AlertDialog(
        onDismissRequest = { dismiss(AlignmentDismissal.BACK) },
        title = { Text("Alignment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Workaround: while this modal window is up, TalkBack does not read the app-wide
                // live region in NavGraph (it sits in the window behind the dialog). Mirror the
                // latest announcement here so the periodic readout is still spoken. Remove once
                // live-region output follows the topmost modal automatically.
                Text(
                    text = announcement.text,
                    modifier =
                        Modifier
                            .size(1.dp)
                            .alpha(0f)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                // a11y: same delivery mechanism as the app-wide live region in
                                // NavGraph; the sequence number in the announcement makes repeats change.
                                contentDescription = announcement.text
                            },
                )
                Text(
                    "Heading: $headingCardinal ($headingDegText) · ${state.compassModeLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                )

                Text(
                    "Alignment: $targetBearingText — $deltaText",
                    style = MaterialTheme.typography.titleMedium,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics {
                                customActions = deltaActions
                            },
                )

                // Visible toggle for the periodic readout (counterpart to the custom action).
                TextButton(
                    onClick = { onAction(GpsAction.SetAlignmentAnnouncing(!autoRead)) },
                    modifier =
                        Modifier.semantics {
                            // a11y: names the action tapping performs; the visible label only shows
                            // current state ("Auto-read: On/Off"), not what tapping it will do.
                            contentDescription = if (autoRead) stopAutoReadLabel else startAutoReadLabel
                        },
                ) { Text(if (autoRead) "Auto-read: On" else "Auto-read: Off") }

                // Visible counterparts to the custom actions on the delta readout.
                TextButton(
                    onClick = { onAction(GpsAction.ResetAlignment) },
                ) { Text("Align to compass heading") }

                if (state.bearingDeg != null) {
                    TextButton(
                        onClick = { onAction(GpsAction.AlignToTarget) },
                    ) { Text(state.targetName?.let { "Align to $it" } ?: "Align to target") }
                }

                if (state.trailBearingDeg != null && state.trailLost) {
                    TextButton(
                        onClick = { onAction(GpsAction.AlignToTrail) },
                    ) { Text("Align to trail") }
                }

                TextButton(
                    onClick = {
                        bearingInput = ""
                        bearingInputError = false
                        showBearingInput = true
                    },
                ) { Text("Set bearing manually") }
            }
        },
        confirmButton = {
            TextButton(onClick = { dismiss(AlignmentDismissal.STOP) }) { Text("Stop alignment") }
        },
        dismissButton = {
            TextButton(onClick = { dismiss(AlignmentDismissal.KEEP_RUNNING) }) { Text("Keep running") }
        },
    )

    // Manual numeric bearing entry — a plain nested form (no custom actions).
    if (showBearingInput) {
        AlertDialog(
            onDismissRequest = { showBearingInput = false },
            title = { Text("Set Alignment Bearing") },
            text = {
                Column {
                    OutlinedTextField(
                        value = bearingInput,
                        onValueChange = {
                            bearingInput = it
                            bearingInputError = false
                        },
                        label = { Text("Bearing (0–360°)") },
                        isError = bearingInputError,
                        singleLine = true,
                    )
                    if (bearingInputError) {
                        Text(
                            "Enter a number between 0 and 360",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val deg = bearingInput.toDoubleOrNull()
                    if (deg == null || deg < 0 || deg > 360) {
                        bearingInputError = true
                    } else {
                        onAction(GpsAction.SetAlignmentBearing(deg))
                        showBearingInput = false
                    }
                }) { Text("Set") }
            },
            dismissButton = {
                TextButton(onClick = { showBearingInput = false }) { Text("Cancel") }
            },
        )
    }
}
