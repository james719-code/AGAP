package com.travelingsalesman.agap.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Tasks
import com.travelingsalesman.agap.BuildConfig
import com.travelingsalesman.agap.domain.model.LocationSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocationRepository @Inject constructor(
    private val fusedLocationClient: FusedLocationProviderClient,
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _currentLocation = MutableStateFlow<Location?>(null)
    val currentLocation: StateFlow<Location?> = _currentLocation.asStateFlow()

    /**
     * One GPS subscription shared by every screen. It stops shortly after the last
     * screen goes away, and recovers by itself once location permission is granted.
     */
    private val sharedUpdates: Flow<Location> =
        merge(
            flow { lastKnownFix()?.let { emit(it) } },
            liveFixes(UPDATE_INTERVAL_MS)
        )
            .filter(::publishIfBetter)
            .retryWhen { cause, _ ->
                Timber.d(cause, "Location updates unavailable; retrying")
                delay(RETRY_DELAY_MS)
                true
            }
            .shareIn(scope, SharingStarted.WhileSubscribed(KEEP_WARM_MS), replay = 1)

    /** The best available position, starting with the last known one. */
    fun getLocationUpdates(): Flow<Location> = sharedUpdates

    /**
     * Returns the best position obtainable within [timeoutMs]. A cached position is used
     * straight away only when it is recent and accurate; otherwise this listens for live
     * fixes and stops as soon as one is good enough. An older position is still returned
     * as a last resort, marked [EmergencyLocationFix.isLastKnown] with no accuracy claim.
     */
    suspend fun getBoundedLocationFix(timeoutMs: Long = 3000L): EmergencyLocationFix {
        var best = lastKnownFix()
        if (best?.isImmediatelyUsable() != true) {
            try {
                withTimeoutOrNull(timeoutMs) {
                    liveFixes(BOUNDED_INTERVAL_MS).firstOrNull { live ->
                        if (LocationFixPolicy.shouldReplace(best?.quality(), live.quality())) best = live
                        best?.isImmediatelyUsable() == true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Live location unavailable; using the last known position if there is one")
            }
        }

        val fix = best ?: return EmergencyLocationFix(
            source = LocationSource.UNKNOWN,
            latitude = null,
            longitude = null,
            accuracyMeters = null,
            timestampMillis = System.currentTimeMillis()
        )
        publishIfBetter(fix)

        val quality = fix.quality()
        val nowMs = SystemClock.elapsedRealtime()
        val isCurrent = LocationFixPolicy.isCurrent(quality, nowMs)
        return EmergencyLocationFix(
            source = LocationSource.GPS,
            latitude = fix.latitude,
            longitude = fix.longitude,
            accuracyMeters = quality.accuracyMeters.takeIf { isCurrent },
            timestampMillis = System.currentTimeMillis() - (nowMs - quality.elapsedRealtimeMs),
            isLastKnown = !isCurrent
        )
    }

    /** Every new fix as it arrives, with nothing cached mixed in. */
    @SuppressLint("MissingPermission")
    private fun liveFixes(intervalMs: Long): Flow<Location> = callbackFlow {
        if (BuildConfig.OFFLINE_TEST) {
            trySend(offlineTestLocation())
            awaitClose { }
            return@callbackFlow
        }
        if (!hasLocationPermission()) throw SecurityException("Location permission not granted")

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val platformListener = LocationListener { location -> trySend(location) }
        fun listenTo(provider: String) {
            runCatching {
                if (locationManager?.isProviderEnabled(provider) == true) {
                    locationManager.requestLocationUpdates(
                        provider, intervalMs, 0f, platformListener, Looper.getMainLooper()
                    )
                }
            }
        }

        // GPS can take minutes to fix indoors. Wi-Fi/cell positioning answers in seconds,
        // so listen to it too; LocationFixPolicy keeps it from displacing a better fix.
        listenTo(LocationManager.NETWORK_PROVIDER)

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it) }
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            // Coarse early fixes are ranked here, so do not let Play services hold them back.
            .setWaitForAccurateLocation(false)
            .build()
        fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { error ->
                Timber.w(error, "Fused location unavailable; using the device GPS directly")
                listenTo(LocationManager.GPS_PROVIDER)
            }

        awaitClose {
            fusedLocationClient.removeLocationUpdates(callback)
            runCatching { locationManager?.removeUpdates(platformListener) }
        }
    }

    /** The best position already known to this app or the phone, however old it is. */
    @SuppressLint("MissingPermission")
    private suspend fun lastKnownFix(): Location? = withContext(Dispatchers.IO) {
        if (BuildConfig.OFFLINE_TEST) return@withContext offlineTestLocation()
        val current = _currentLocation.value
        if (current?.isImmediatelyUsable() == true) return@withContext current

        val fused = runCatching {
            Tasks.await(fusedLocationClient.lastLocation, LAST_LOCATION_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }.getOrNull()
        (listOfNotNull(current, fused) + platformLastKnown()).fold(null as Location?) { best, candidate ->
            if (LocationFixPolicy.shouldReplace(best?.quality(), candidate.quality())) candidate else best
        }
    }

    @SuppressLint("MissingPermission")
    private fun platformLastKnown(): List<Location> {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return emptyList()
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
    }

    @Synchronized
    private fun publishIfBetter(location: Location): Boolean {
        if (!LocationFixPolicy.shouldReplace(_currentLocation.value?.quality(), location.quality())) return false
        _currentLocation.value = location
        return true
    }

    private fun hasLocationPermission(): Boolean =
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    private fun Location.quality() = FixQuality(
        elapsedRealtimeMs = TimeUnit.NANOSECONDS.toMillis(elapsedRealtimeNanos),
        // Location.accuracy is 0 when missing, which would otherwise look perfect.
        accuracyMeters = accuracy.takeIf { hasAccuracy() && it > 0f },
        speedMps = speed.takeIf { hasSpeed() }
    )

    private fun Location.isImmediatelyUsable(): Boolean =
        LocationFixPolicy.isImmediatelyUsable(quality(), SystemClock.elapsedRealtime())

    private fun offlineTestLocation() = Location("offline-test").apply {
        latitude = 13.1391
        longitude = 123.7438
        accuracy = 5f
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    private companion object {
        const val UPDATE_INTERVAL_MS = 5_000L
        const val BOUNDED_INTERVAL_MS = 1_000L
        const val RETRY_DELAY_MS = 5_000L
        const val LAST_LOCATION_TIMEOUT_MS = 1_000L

        /** Keeps GPS warm while moving between screens, e.g. from Home to the report form. */
        const val KEEP_WARM_MS = 30_000L
    }
}
