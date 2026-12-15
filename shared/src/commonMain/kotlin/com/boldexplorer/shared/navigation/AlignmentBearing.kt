package com.boldexplorer.shared.navigation

import com.boldexplorer.shared.model.HeadingReading
import com.boldexplorer.shared.settings.CompassMode

/** Which north a bearing or heading is measured from. The two differ by the local declination. */
enum class NorthReference(
    val label: String,
) {
    TRUE("true north"),
    MAGNETIC("magnetic"),
}

/**
 * An alignment target that remembers its north reference, so a later compass-mode change cannot
 * reinterpret it (#146). Bearings computed from coordinates are [NorthReference.TRUE]; ones the user
 * reads off the compass are in whatever reference that heading was in.
 */
data class AlignmentBearing(
    val deg: Double,
    val reference: NorthReference,
)

fun CompassMode.northReference(): NorthReference =
    when (this) {
        CompassMode.TRUE -> NorthReference.TRUE
        CompassMode.MAGNETIC -> NorthReference.MAGNETIC
    }

/** The heading in [reference], or null when it cannot be known (true north needs a GPS fix). */
fun HeadingReading.headingIn(reference: NorthReference): Double? =
    when (reference) {
        NorthReference.TRUE -> trueNorth
        NorthReference.MAGNETIC -> magnetic
    }
