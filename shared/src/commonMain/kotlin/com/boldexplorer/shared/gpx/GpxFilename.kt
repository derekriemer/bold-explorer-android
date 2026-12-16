package com.boldexplorer.shared.gpx

/** Builds safe `.gpx` filenames from user-visible names. */
object GpxFilename {
    private val invalid = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

    /** Returns `<sanitized name>.gpx`, or `<fallbackBase>.gpx` when the name has nothing usable. */
    fun forName(
        name: String,
        fallbackBase: String,
    ): String {
        val cleaned = name.replace(invalid, "_").trim().trimEnd('.', ' ')
        val usable = cleaned.isNotEmpty() && cleaned.any { it != '_' }
        return (if (usable) cleaned else fallbackBase) + ".gpx"
    }
}
