package com.travelingsalesman.agap

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.travelingsalesman.agap.core.bluetooth.BleMeshManager
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.bluetooth.BleMeshService
import com.travelingsalesman.agap.core.bluetooth.ResponderTelemetryService
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.local.ServerConfigManager
import com.travelingsalesman.agap.data.local.entity.NotificationEntity
import com.travelingsalesman.agap.data.repository.NotificationRepository
import com.travelingsalesman.agap.ui.navigation.AgapDestinations
import com.travelingsalesman.agap.ui.navigation.AgapNavGraph
import com.travelingsalesman.agap.ui.sos.SosAlertHost
import com.travelingsalesman.agap.core.checkin.CheckInManager
import com.travelingsalesman.agap.core.sos.CitizenSosTracker
import com.travelingsalesman.agap.ui.theme.AGAPTheme
import com.travelingsalesman.agap.worker.SyncWorker
import dagger.hilt.android.AndroidEntryPoint
import dagger.Lazy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var authTokenManager: AuthTokenManager

    @Inject
    lateinit var bleMeshManager: Lazy<BleMeshManager>

    @Inject
    lateinit var citizenSosTracker: CitizenSosTracker

    @Inject
    lateinit var checkInManager: CheckInManager

    @Inject
    lateinit var notificationRepository: NotificationRepository

    /** The incident of a task whose notification was tapped, until its page opens. */
    private var tappedIncidentId by mutableStateOf<String?>(null)

    private val requestPermissionsLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { grants ->
            BleMeshLog.i(
                "PERMISSION_RESULT",
                "scan" to grants[Manifest.permission.BLUETOOTH_SCAN],
                "advertise" to grants[Manifest.permission.BLUETOOTH_ADVERTISE],
                "connect" to grants[Manifest.permission.BLUETOOTH_CONNECT],
                "fineLocation" to grants[Manifest.permission.ACCESS_FINE_LOCATION],
                "nearbyWifi" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) grants[Manifest.permission.NEARBY_WIFI_DEVICES] else null
            )

            if (hasCorePermissions()) {
                checkAndRequestBluetoothEnable()
                startBleMeshForegroundService()
                requestBatteryOptimizationExemptionIfNeeded()
            } else {
                BleMeshLog.w("BLE_PERMISSIONS_STILL_MISSING")
            }
        }

    private val enableBluetoothLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->

            if (
                result.resultCode ==
                RESULT_OK
            ) {

                BleMeshLog.i("BLUETOOTH_ENABLE_CONFIRMED")

                bleMeshManager
                    .get()
                    .checkHardwareSupport()

                if (
                    hasCorePermissions()
                ) {

                    startBleMeshForegroundService()
                }

            } else {

                BleMeshLog.w("BLUETOOTH_ENABLE_CANCELLED")
            }
        }

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {

        enableEdgeToEdge()

        super.onCreate(savedInstanceState)
        // Android gives the same intent again when it restores the app or opens it from the recent apps.
        val isFromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !isFromHistory) readTappedTask(intent)

        if (BuildConfig.HOSTED_BACKEND && !BuildConfig.OFFLINE_TEST) {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    authTokenManager.authToken.map { !it.isNullOrBlank() }.distinctUntilChanged().collectLatest { signedIn ->
                        if (!signedIn) return@collectLatest
                        while (isActive) {
                            if (!ServerConfigManager.isBleOnlyActive) SyncWorker.enqueueEventDrivenSync(applicationContext)
                            delay(15_000L)
                        }
                    }
                }
            }
        }

        /*
         * SplashActivity has ALREADY resolved this.
         *
         * There is no DataStore wait before rendering.
         */
        val initialDestination =
            intent.getStringExtra(
                EXTRA_START_DESTINATION
            )
                ?: AgapDestinations.LOGIN_ROUTE

        val initialDarkMode =
            intent.getBooleanExtra(
                EXTRA_INITIAL_DARK_MODE,
                true
            )

        Timber.d(
            "MainActivity immediately rendering: $initialDestination"
        )


        setContent {

            /*
             * Theme can still update reactively after startup.
             */
            val isDarkMode by
            authTokenManager
                .isDarkMode
                .collectAsStateWithLifecycle(
                    initialValue =
                        initialDarkMode
                )

            /*
             * Authentication is checked here ONLY for
             * background BLE initialization.
             *
             * It does NOT block UI rendering.
             */
            val authToken by authTokenManager.authToken.collectAsStateWithLifecycle(initialValue = null)
            LaunchedEffect(authToken) {
                if (!authToken.isNullOrBlank()) checkAndRequestPermissions()
            }

            /*
             * Draw immediately.
             *
             * NO isAuthReady.
             * NO blank branch.
             * NO second loader.
             */
            // The window background mirrors the splash, so until Compose has
            // drawn, the splash brand stays on screen. The app then fades in over it.
            val appAlpha = remember { Animatable(0f) }
            LaunchedEffect(Unit) { appAlpha.animateTo(1f, tween(durationMillis = 320)) }

            Box(Modifier.fillMaxSize().graphicsLayer { alpha = appAlpha.value }) {
            AGAPTheme(
                darkTheme =
                    isDarkMode
            ) {

                AgapNavGraph(

                    startDestination =
                        initialDestination,

                    openIncidentId = tappedIncidentId,
                    onIncidentOpened = { tappedIncidentId = null },

                    onSosClick = {

                        Timber.d(
                            "CRITICAL: SOS ACTION TRIGGERED FROM NAV BAR"
                        )

                        bleMeshManager
                            .get()
                            .ensureBluetoothEnabled()

                        if (
                            !hasCorePermissions()
                        ) {

                            checkAndRequestPermissions()
                        }
                    },

                    modifier =
                        Modifier.fillMaxSize()
                )
                SosAlertHost()
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readTappedTask(intent)
    }

    private fun readTappedTask(intent: Intent) {
        tappedIncidentId = intent.getStringExtra(EXTRA_TASK_INCIDENT_ID) ?: return
        lifecycleScope.launch { notificationRepository.markAsRead(intent.getLongExtra(EXTRA_TASK_NOTIFICATION_ID, 0L)) }
    }

    override fun onResume() {

        super.onResume()

        // Android may have refused to start location sharing while the app was in the background.
        citizenSosTracker.retry()
        // Alarms are lost if the app was force-stopped.
        checkInManager.resumeInBackground()

        lifecycleScope.launch {

            val token =
                authTokenManager.getAuthToken()

            if (
                !token.isNullOrBlank() &&
                hasCorePermissions()
            ) {

                startBleMeshForegroundService()
            }
        }
    }

    /**
     * Permissions required for the BLE relay itself.
     *
     * Android 12+ uses the Nearby Devices runtime permissions. GPS/location is
     * intentionally NOT part of this gate; location is required when creating an
     * SOS fix, but a phone must still be able to relay somebody else's BLE packet.
     * Android 11 and lower require fine location for BLE scanning.
     */
    fun hasCorePermissions(): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scanGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
            val connectGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
            val advertiseGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.BLUETOOTH_ADVERTISE
            ) == PackageManager.PERMISSION_GRANTED
            val locationGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            scanGranted && connectGranted && advertiseGranted && locationGranted
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }

        BleMeshLog.d(
            "BLE_PERMISSION_GATE",
            "sdk" to Build.VERSION.SDK_INT,
            "granted" to granted
        )
        return granted
    }

    private fun startBleMeshForegroundService() {
        if (BuildConfig.OFFLINE_TEST) return

        try {
            // The foreground service owns Nearby/GATT lifecycle. Starting the
            // manager again here caused duplicate start pulses on Activity resume.
            BleMeshService.start(this)

            startResponderTelemetryService()

            Timber.i(
                "BLE Mesh and periodic sync started."
            )

        } catch (e: Exception) {

            Timber.e(
                e,
                "Failed to start BLE Mesh."
            )
        }
    }

    private fun startResponderTelemetryService() {
        lifecycleScope.launch {
            val role = authTokenManager.userRole.first()
            if (role?.uppercase() == "RESPONDER" || role?.uppercase() == "ADMIN") {
                val hasCoarse = ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val hasFine = ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (!hasCoarse && !hasFine) {
                    Timber.w("Responder telemetry service deferred: Location permission not granted.")
                    return@launch
                }
                try {
                    val telemetryIntent = Intent(this@MainActivity, ResponderTelemetryService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(telemetryIntent)
                    } else {
                        startService(telemetryIntent)
                    }
                    Timber.i("Responder Telemetry Service started.")
                } catch (e: Exception) {
                    Timber.e(e, "Failed to start Responder Telemetry Service.")
                }
            }
        }
    }


    fun requestBluetoothEnable() {

        try {

            val intent =
                Intent(
                    BluetoothAdapter.ACTION_REQUEST_ENABLE
                )

            enableBluetoothLauncher.launch(
                intent
            )

        } catch (e: Exception) {

            Timber.e(
                e,
                "Unable to request Bluetooth enable."
            )
        }
    }

    private fun checkAndRequestBluetoothEnable() {

        if (
            !bleMeshManager
                .get()
                .meshState
                .value
                .isEnabled
        ) {

            requestBluetoothEnable()
        }
    }

    fun checkAndRequestPermissions() {
        if (BuildConfig.OFFLINE_TEST) return
        lifecycleScope.launch {
            val permissions = mutableListOf<String>()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                permissions.add(Manifest.permission.BLUETOOTH_SCAN)
                permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
                permissions.add(Manifest.permission.BLUETOOTH_ADVERTISE)
                permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
                permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            } else {
                permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
                permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Nearby Connections uses this in addition to Bluetooth permissions.
                // It is NOT part of the BLE fallback gate: denying it disables Nearby
                // but must not disable native GATT emergency relay.
                permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES)
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }

            val missingPermissions = permissions.filter { permission ->
                ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    permission
                ) != PackageManager.PERMISSION_GRANTED
            }

            if (missingPermissions.isNotEmpty()) {
                BleMeshLog.i(
                    "PERMISSION_REQUEST",
                    "count" to missingPermissions.size,
                    "permissions" to missingPermissions.joinToString(",") { it.substringAfterLast('.') }
                )
                requestPermissionsLauncher.launch(missingPermissions.toTypedArray())
            } else {
                checkAndRequestBluetoothEnable()
                startBleMeshForegroundService()
                requestBatteryOptimizationExemptionIfNeeded()
            }
        }
    }

    /**
     * The relay is intended to remain reachable for emergency packets while the
     * phone is idle. Android always asks the user before adding the app to the
     * battery-optimization allowlist.
     */
    private fun requestBatteryOptimizationExemptionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return

        val powerManager = getSystemService(PowerManager::class.java)
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) return

        val preferences = getSharedPreferences(BATTERY_OPTIMIZATION_PREFS, MODE_PRIVATE)
        if (preferences.getBoolean(BATTERY_OPTIMIZATION_REQUESTED, false)) return

        try {
            preferences.edit().putBoolean(BATTERY_OPTIMIZATION_REQUESTED, true).apply()
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
            )
            Timber.i("Requested battery optimization exemption for BLE relay")
        } catch (e: Exception) {
            Timber.w(e, "Battery optimization settings are unavailable")
        }
    }

    companion object {

        const val EXTRA_START_DESTINATION =
            "agap_start_destination"

        const val EXTRA_INITIAL_DARK_MODE =
            "agap_initial_dark_mode"

        private const val EXTRA_TASK_INCIDENT_ID = "agap_task_incident_id"
        private const val EXTRA_TASK_NOTIFICATION_ID = "agap_task_notification_id"

        /** Opens the page of a task, in the app that is already running if there is one. */
        fun openTask(context: Context, task: NotificationEntity): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_TASK_INCIDENT_ID, task.referenceId)
                .putExtra(EXTRA_TASK_NOTIFICATION_ID, task.id)

        private const val BATTERY_OPTIMIZATION_PREFS = "battery_optimization"
        private const val BATTERY_OPTIMIZATION_REQUESTED = "request_attempted"
    }
}
