package com.boldexplorer.shared.navigation

/**
 * How the user left the alignment surface. One definition so every platform answers "does leaving
 * this stop alignment?" the same way (see docs/alignment-lifecycle.md).
 *
 * Alignment owns an audio session and a compass loop, so a dismissal the user did not choose
 * deliberately must not leave them running with no visible surface. Only [KEEP_RUNNING] is an
 * explicit, separately labelled request to do that.
 */
enum class AlignmentDismissal(
    val stopsAlignment: Boolean,
) {
    /** System Back, the back gesture, or a tap outside the dialog — whatever the platform's cancel is. */
    BACK(stopsAlignment = true),

    /** The explicit "Stop alignment" control or accessibility action. */
    STOP(stopsAlignment = true),

    /** The explicit "Keep running" control: close the surface, leave alignment active. */
    KEEP_RUNNING(stopsAlignment = false),
}
