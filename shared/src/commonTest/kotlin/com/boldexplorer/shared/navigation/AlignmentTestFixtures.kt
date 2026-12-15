package com.boldexplorer.shared.navigation

import com.boldexplorer.shared.model.HeadingReading

/** A reading with no declination: magnetic and true north agree, so either reference gives [deg]. */
fun noDeclination(deg: Double?): HeadingReading? = deg?.let { HeadingReading(magnetic = it, trueNorth = it, timestamp = 0L) }

/** A reading where true north is [declinationDeg] east of magnetic, as GeomagneticField reports it. */
fun withDeclination(
    magnetic: Double,
    declinationDeg: Double,
    hasFix: Boolean = true,
): HeadingReading =
    HeadingReading(
        magnetic = magnetic,
        trueNorth = if (hasFix) (magnetic + declinationDeg + 360.0) % 360.0 else null,
        timestamp = 0L,
    )
