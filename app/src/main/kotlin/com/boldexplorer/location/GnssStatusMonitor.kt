package com.boldexplorer.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.boldexplorer.audio.EventLog
import com.boldexplorer.audio.LogEntry
import com.boldexplorer.shared.location.GnssDiagnostics
import com.boldexplorer.shared.location.SatelliteInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Issue #130: satellite/signal diagnostics for multipath triage. Android exposes no HDOP, so this
 * records what the platform does provide — satellites visible/used, per-constellation counts and
 * carrier-to-noise density (C/N0) of the satellites in the fix. Surfaced on the Debug screen and
 * written to the audio log (throttled to [LOG_INTERVAL_MS]) so position-instability findings can
 * be examined after the walk.
 *
 * Reference-counted: each location provider calls [acquire] while its location flow is active and
 * [release] when it stops, so the status callback runs only while GPS is in use.
 */
@Singleton
class GnssStatusMonitor
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val audioEventLog: EventLog,
    ) {
        private val locationManager = context.getSystemService(LocationManager::class.java)
        private val handler = Handler(Looper.getMainLooper())
        private val _diagnostics = MutableStateFlow<GnssDiagnostics?>(null)
        val diagnostics: StateFlow<GnssDiagnostics?> = _diagnostics.asStateFlow()

        private var holders = 0
        private var registered = false
        private var lastLoggedMs = 0L

        private val callback =
            object : GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    val satellites =
                        (0 until status.satelliteCount).map { i ->
                            SatelliteInfo(
                                constellation = constellationName(status.getConstellationType(i)),
                                cn0DbHz = status.getCn0DbHz(i),
                                usedInFix = status.usedInFix(i),
                            )
                        }
                    val now = System.currentTimeMillis()
                    val summary = GnssDiagnostics.summarize(now, satellites)
                    _diagnostics.value = summary
                    if (now - lastLoggedMs >= LOG_INTERVAL_MS) {
                        lastLoggedMs = now
                        audioEventLog.append(
                            LogEntry(
                                timestampMs = now,
                                kind = LogEntry.Kind.DETECTION_STATE,
                                trigger = "GnssStatus",
                                inputs = "",
                                outputs = summary.describe(),
                                played = "",
                            ),
                        )
                    }
                }
            }

        @SuppressLint("MissingPermission")
        fun acquire() {
            synchronized(this) {
                holders++
                if (registered || !hasLocationPermission()) return
                registered = runCatching { locationManager.registerGnssStatusCallback(callback, handler) }.getOrDefault(false)
            }
        }

        fun release() {
            synchronized(this) {
                if (holders > 0) holders--
                if (holders == 0 && registered) {
                    locationManager.unregisterGnssStatusCallback(callback)
                    registered = false
                    _diagnostics.value = null
                }
            }
        }

        private fun hasLocationPermission(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        private fun constellationName(type: Int): String =
            when (type) {
                GnssStatus.CONSTELLATION_GPS -> "GPS"
                GnssStatus.CONSTELLATION_SBAS -> "SBAS"
                GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
                GnssStatus.CONSTELLATION_QZSS -> "QZSS"
                GnssStatus.CONSTELLATION_BEIDOU -> "BEIDOU"
                GnssStatus.CONSTELLATION_GALILEO -> "GALILEO"
                GnssStatus.CONSTELLATION_IRNSS -> "IRNSS"
                else -> "OTHER"
            }

        companion object {
            private const val LOG_INTERVAL_MS = 5_000L
        }
    }
