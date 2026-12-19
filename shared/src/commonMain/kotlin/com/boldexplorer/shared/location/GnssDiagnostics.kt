package com.boldexplorer.shared.location

/** One satellite as reported by the platform's GNSS status callback. */
data class SatelliteInfo(
    val constellation: String,
    val cn0DbHz: Float,
    val usedInFix: Boolean,
)

/**
 * Multipath-relevant summary of the satellites in view (issue #130).
 *
 * Android exposes no HDOP, so the usable indicators are satellite counts and carrier-to-noise
 * density: a low or uneven C/N0 across satellites that are in the fix points at reflections.
 */
data class GnssDiagnostics(
    val timestampMs: Long,
    val visible: Int,
    val usedInFix: Int,
    val meanCn0UsedDbHz: Float?,
    val minCn0UsedDbHz: Float?,
    val maxCn0UsedDbHz: Float?,
    // Used-in-fix counts per constellation, e.g. GPS=7, GALILEO=3.
    val usedByConstellation: Map<String, Int>,
) {
    /** Compact single-line form for the audio log and the Debug screen. */
    fun describe(): String {
        val cn0 =
            if (meanCn0UsedDbHz == null) {
                "cn0=n/a"
            } else {
                "cn0 mean=${fmt1(meanCn0UsedDbHz)} min=${fmt1(minCn0UsedDbHz!!)} max=${fmt1(maxCn0UsedDbHz!!)} dBHz"
            }
        val constellations =
            usedByConstellation.entries
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}=${it.value}" }
                .ifEmpty { "none" }
        return "used=$usedInFix/$visible, $cn0, constellations=$constellations"
    }

    companion object {
        fun summarize(
            timestampMs: Long,
            satellites: List<SatelliteInfo>,
        ): GnssDiagnostics {
            // A C/N0 of 0 means "not measured", not "silent" — exclude it from the statistics.
            val used = satellites.filter { it.usedInFix }
            val measured = used.map { it.cn0DbHz }.filter { it > 0f }
            return GnssDiagnostics(
                timestampMs = timestampMs,
                visible = satellites.size,
                usedInFix = used.size,
                meanCn0UsedDbHz = if (measured.isEmpty()) null else measured.sum() / measured.size,
                minCn0UsedDbHz = measured.minOrNull(),
                maxCn0UsedDbHz = measured.maxOrNull(),
                usedByConstellation = used.groupingBy { it.constellation }.eachCount(),
            )
        }

        // Locale-independent one-decimal formatting (commonMain has no String.format).
        private fun fmt1(v: Float): String {
            val tenths = kotlin.math.round(v * 10f).toInt()
            return "${tenths / 10}.${kotlin.math.abs(tenths % 10)}"
        }
    }
}
