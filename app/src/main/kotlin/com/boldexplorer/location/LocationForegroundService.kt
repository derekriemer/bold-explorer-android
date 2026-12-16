package com.boldexplorer.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.graphics.drawable.Icon
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Keeps the process alive and GPS running when the screen is off.
 *
 * Start via ACTION_START; it switches the active location provider to background mode
 * (50 m accuracy gate) and holds a subscription to keep the SharedFlow upstream active.
 * The ViewModel also subscribes to the same SharedFlow, so location updates continue
 * seamlessly when the user returns to the app.
 *
 * Stop via ACTION_STOP (only when idle), ACTION_STOP_ALL (notification Stop button), or removal
 * from recents (onTaskRemoved). The last two end all sessions; see ADR 0003.
 */
@AndroidEntryPoint
class LocationForegroundService : Service() {
    @Inject
    lateinit var locationProvider: LocationProviderRouter

    @Inject
    lateinit var backgroundSession: GpsBackgroundSession

    @Inject
    lateinit var subscribers: LocationSubscriberRegistry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var locationJob: Job? = null
    private var stateJob: Job? = null

    @Volatile
    private var tracking = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_START, null -> {
                startTracking()
            }

            // Explicit user stop from the notification: ends everything, not only when idle.
            ACTION_STOP_ALL -> {
                endEverything()
            }

            // null = restarted by Android after process kill
            ACTION_STOP -> {
                if (!backgroundSession.state.value.needsForegroundService) {
                    stopTracking()
                    stopSelf()
                }
            }
        }
        // Session state lives in memory and dies with the process, so a restarted service would hold
        // GPS with no session behind it. Never restart.
        return START_NOT_STICKY
    }

    /** Policy (#54): removing the app from recents ends navigation, recording and debug outputs. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        endEverything()
        super.onTaskRemoved(rootIntent)
    }

    private fun endEverything() {
        // Stop observing state first: otherwise a collector already dispatched by endAllSessions()
        // can re-post the ongoing notification after it was removed, leaving an undismissable one.
        stopTracking()
        backgroundSession.endAllSessions()
        stopSelf()
    }

    private fun startTracking() {
        tracking = true
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        locationProvider.setBackgroundMode(true)

        // Subscribe to the shared flow so the GPS upstream stays active.
        // Actual location data is consumed by the ViewModel via the same SharedFlow.
        if (locationJob == null) {
            locationJob =
                locationProvider.locationFlow
                    .launchIn(scope)
        }
        subscribers.acquire(SUBSCRIBER_ID)
        backgroundSession.onServiceStarted()
        if (stateJob == null) {
            stateJob =
                backgroundSession.state
                    .map { it.activeModes }
                    .distinctUntilChanged()
                    .onEach {
                        // Serialised with stopTracking() on the main thread and re-checked, so a late
                        // emission cannot resurrect the notification.
                        withContext(Dispatchers.Main.immediate) {
                            if (tracking) {
                                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
                            }
                        }
                    }.launchIn(scope)
        }
    }

    private fun stopTracking() {
        tracking = false
        locationProvider.setBackgroundMode(false)
        locationJob?.cancel()
        locationJob = null
        stateJob?.cancel()
        stateJob = null
        subscribers.release(SUBSCRIBER_ID)
        backgroundSession.onServiceStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTracking()
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                "Location Tracking",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Active GPS tracking for trail navigation"
                setShowBadge(false)
            }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent =
            PendingIntent.getService(
                this,
                0,
                Intent(this, LocationForegroundService::class.java).setAction(ACTION_STOP_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return Notification
            .Builder(this, CHANNEL_ID)
            .setContentTitle("Bold Explorer")
            .setContentText(describeModes(backgroundSession.state.value.activeModes))
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Stop",
                    stopIntent,
                ).build())
            .build()
    }

    private fun describeModes(modes: Set<GpsBackgroundMode>): String {
        val parts =
            buildList {
                if (GpsBackgroundMode.AutoRecord in modes) add("Recording trail")
                if (GpsBackgroundMode.TrailFollow in modes || GpsBackgroundMode.CollectionFollow in modes) add("Following trail")
                if (GpsBackgroundMode.BeaconNavigation in modes) add("Beacon navigation")
            }
        return if (parts.isEmpty()) "GPS tracking active" else parts.joinToString(", ")
    }

    companion object {
        const val ACTION_START = "com.boldexplorer.location.START"
        const val ACTION_STOP = "com.boldexplorer.location.STOP"
        const val ACTION_STOP_ALL = "com.boldexplorer.location.STOP_ALL"
        const val SUBSCRIBER_ID = "foreground-service"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "bold_explorer_location"
    }
}
