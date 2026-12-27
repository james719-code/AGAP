package com.travelingsalesman.agap.core.bluetooth

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.travelingsalesman.agap.MainActivity
import com.travelingsalesman.agap.core.network.AgapApiService
import com.travelingsalesman.agap.core.network.NetworkMonitor
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.dao.ReportDao
import com.travelingsalesman.agap.data.remote.dto.LocationUpdatePayload
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import timber.log.Timber
import javax.inject.Inject

import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.content.ContextCompat

@AndroidEntryPoint
class CitizenSosTelemetryService : Service() {

    @Inject
    lateinit var apiService: AgapApiService

    @Inject
    lateinit var networkMonitor: NetworkMonitor

    @Inject
    lateinit var sosLocationRelay: SosLocationRelay

    @Inject
    lateinit var authTokenManager: AuthTokenManager

    @Inject
    lateinit var activeSosStore: ActiveSosStore

    @Inject
    lateinit var reportDao: ReportDao

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val locationQueue = Channel<Location>(capacity = Channel.CONFLATED)

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback

    @Volatile
    private var activeIncidentId: String? = null

    @Volatile
    private var activeIncidentNumericId: Long? = null

    @Volatile
    private var transportToken: String? = null

    /** Only touched by the coroutine that processes locations. */
    private var unsentLocation: Location? = null

    /** The newest fix, whether or not it has been sent. */
    @Volatile
    private var latestLocation: Location? = null

    @Volatile
    private var emergencyType: String? = null

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    latestLocation = location
                    locationQueue.trySend(location)
                }
            }
        }

        serviceScope.launch {
            while (isActive) nextLocation()?.let { processLocationUpdate(it) }
        }

        startForegroundServiceNotification()
        startLocationUpdates()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_SOS_TRACKING) {
            Timber.i("CitizenSosTelemetryService: received stop intent, stopping tracking service")
            transportToken = null
            stopSelf()
            return START_NOT_STICKY
        }

        intent?.getStringExtra(EXTRA_INCIDENT_ID)?.let { id ->
            if (activeIncidentId != id) {
                activeIncidentId = id
                activeIncidentNumericId = id.toLongOrNull()
                // The server has only just accepted the SOS. Someone who is not moving produces
                // no new fix, so give the server the position it may still be missing.
                if (activeIncidentNumericId != null) latestLocation?.let(locationQueue::trySend)
            }
            transportToken = intent.getStringExtra(EXTRA_TRANSPORT_TOKEN)
            emergencyType = intent.getStringExtra(EXTRA_EMERGENCY_TYPE)
        }

        // If Android restarts the service, it needs the incident details again.
        return START_REDELIVER_INTENT
    }

    private fun startLocationUpdates() {
        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            LOCATION_INTERVAL_MS
        )
            .setMinUpdateIntervalMillis(LOCATION_MIN_INTERVAL_MS)
            .setMinUpdateDistanceMeters(LOCATION_MIN_DISTANCE_METERS)
            .build()

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
            Timber.i("CitizenSosTelemetryService: Started high-accuracy location tracking for active SOS")
        } catch (unlikely: SecurityException) {
            Timber.e(unlikely, "CitizenSosTelemetryService: Location permission unavailable")
        }
    }

    /**
     * The next fix, or the last undelivered one after a pause. Someone who stops walking
     * produces no further fixes, so their final position has to be retried.
     * Once it is out, SosKeepAlive repeats it.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun nextLocation(): Location? = select {
        locationQueue.onReceive { it }
        onTimeout(UNSENT_RETRY_MS) { unsentLocation }
    }

    private fun markSent(location: Location, isOnServer: Boolean) {
        unsentLocation = null
        activeSosStore.recordSent(
            transportToken = transportToken ?: return,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = location.accuracy,
            isOnServer = isOnServer
        )
    }

    /** An SOS sent without a location gets one here, so a later upload of the report includes it. */
    private suspend fun addMissingReportPosition(location: Location) {
        val token = transportToken ?: return
        try {
            reportDao.addMissingPosition(
                token = token,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy.takeIf { location.hasAccuracy() }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "CitizenSosTelemetryService: Could not add the position to the saved SOS")
        }
    }

    private suspend fun processLocationUpdate(location: Location) {
        if (activeIncidentId == null) return
        addMissingReportPosition(location)
        val isOnline = networkMonitor.isOnline.firstOrNull() ?: false

        if (isOnline && activeIncidentNumericId != null) {
            try {
                val numId = activeIncidentNumericId!!
                val response = apiService.updateIncidentLocation(numId, LocationUpdatePayload(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    altitude = location.altitude,
                    gpsAccuracy = location.accuracy.toDouble()
                ))
                if (response.isSuccessful) {
                    markSent(location, isOnServer = true)
                    Timber.d("CitizenSosTelemetryService: Uploaded online location update for incident #%d (%.5f, %.5f)", numId, location.latitude, location.longitude)
                    return
                }
            } catch (e: Exception) {
                Timber.w(e, "CitizenSosTelemetryService: Online location update failed, falling back to BLE mesh broadcast")
            }
        }

        // Offline / Mesh fallback location broadcast
        broadcastMeshLocation(location)
    }

    private suspend fun broadcastMeshLocation(location: Location) {
        val token = transportToken ?: return
        try {
            val queued = sosLocationRelay.send(
                transportTokenHex = token,
                emergencyType = emergencyType ?: return,
                originDeviceId = authTokenManager.deviceId.firstOrNull(),
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy
            )
            if (queued) markSent(location, isOnServer = false) else unsentLocation = location
            if (queued) Timber.d("CitizenSosTelemetryService: Queued mesh location update")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "CitizenSosTelemetryService: Failed to queue mesh location update")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {}
        serviceScope.cancel()
        Timber.i("CitizenSosTelemetryService: Destroyed SOS tracking service")
        super.onDestroy()
    }

    private fun startForegroundServiceNotification() {
        val channelId = "agap_citizen_sos_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "AGAP SOS Tracking",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifies when real-time SOS location tracking is active for emergency responders"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_IMMUTABLE
            } else {
                0
            }
        )

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("🚨 AGAP SOS Live Tracking Active")
            .setContentText("Responders see your location when your phone can find it")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    CITIZEN_SOS_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(CITIZEN_SOS_NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Timber.e(e, "CitizenSosTelemetryService: Unable to start foreground notification due to missing permission or FGS restriction")
            stopSelf()
        }
    }

    companion object {
        const val CITIZEN_SOS_NOTIFICATION_ID = 2002
        private const val UNSENT_RETRY_MS = 15_000L
        const val LOCATION_INTERVAL_MS = 5_000L
        const val LOCATION_MIN_INTERVAL_MS = 3_000L
        const val LOCATION_MIN_DISTANCE_METERS = 3f

        const val EXTRA_INCIDENT_ID = "extra_incident_id"
        const val EXTRA_TRANSPORT_TOKEN = "extra_transport_token"
        const val EXTRA_EMERGENCY_TYPE = "extra_emergency_type"
        const val ACTION_START_SOS_TRACKING = "com.travelingsalesman.agap.action.START_SOS_TRACKING"
        const val ACTION_STOP_SOS_TRACKING = "com.travelingsalesman.agap.action.STOP_SOS_TRACKING"

        /** Returns false when tracking could not start, for example without location permission. */
        fun startTracking(
            context: Context,
            incidentId: String?,
            transportToken: String?,
            emergencyType: String?
        ): Boolean {
            if (com.travelingsalesman.agap.BuildConfig.OFFLINE_TEST) return true
            val hasCoarse = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasFine = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!hasCoarse && !hasFine) {
                Timber.w("CitizenSosTelemetryService: Location permission not granted. Deferring tracking start.")
                return false
            }

            val intent = Intent(context, CitizenSosTelemetryService::class.java).apply {
                action = ACTION_START_SOS_TRACKING
                incidentId?.let { putExtra(EXTRA_INCIDENT_ID, it) }
                putExtra(EXTRA_TRANSPORT_TOKEN, transportToken)
                putExtra(EXTRA_EMERGENCY_TYPE, emergencyType)
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (e: Exception) {
                Timber.e(e, "CitizenSosTelemetryService: Failed to start foreground tracking service")
                false
            }
        }

        fun stopTracking(context: Context) {
            if (com.travelingsalesman.agap.BuildConfig.OFFLINE_TEST) return
            val intent = Intent(context, CitizenSosTelemetryService::class.java).apply {
                action = ACTION_STOP_SOS_TRACKING
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Timber.e(e, "CitizenSosTelemetryService: Failed to stop tracking service")
            }
        }
    }
}

