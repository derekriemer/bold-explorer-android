package com.boldexplorer.shared.navigation

/**
 * The periodic spoken readout while alignment is active (#50). One definition of the cadence and of
 * what is worth saying, shared by the timer and every user-facing string that mentions it.
 */
object AlignmentAnnouncements {
    const val INTERVAL_MS: Long = 5_000L

    /** [INTERVAL_MS] in whole seconds, for labels such as "every 5 seconds". */
    val intervalSeconds: Int get() = (INTERVAL_MS / 1_000L).toInt()

    /**
     * The next reading to speak, or null when there is nothing new to say: no usable heading or
     * bearing yet, or a reading identical to [lastSpoken]. Silence is preferred to filler — a repeat
     * carries no information, and the user can ask for the current reading on demand.
     */
    fun next(
        relativeDeg: Double?,
        lastSpoken: String?,
    ): String? {
        val reading = relativeDeg?.let { BearingComputer.toAlignmentRelative(it) } ?: return null
        return reading.takeIf { it != lastSpoken }
    }
}
