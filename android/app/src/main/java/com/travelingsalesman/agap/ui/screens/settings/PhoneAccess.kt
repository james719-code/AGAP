package com.travelingsalesman.agap.ui.screens.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.travelingsalesman.agap.R
import com.travelingsalesman.agap.core.sos.SosTileService

/** What Android currently lets AGAP do. Read again whenever the user comes back to the page. */
internal data class PhoneAccess(
    val location: Boolean,
    val nearbyDevices: Boolean,
    val notifications: Boolean,
    val exactAlarms: Boolean,
    val background: Boolean
)

internal val locationPermissions = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION
)

internal fun nearbyPermissions(): Array<String> = when {
    // Older Android ties Bluetooth scanning to location.
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> locationPermissions
    else -> buildList {
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
        add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    }.toTypedArray()
}

internal fun readPhoneAccess(context: Context): PhoneAccess {
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val location = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)
    return PhoneAccess(
        location = location,
        nearbyDevices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            granted(Manifest.permission.BLUETOOTH_SCAN) &&
                granted(Manifest.permission.BLUETOOTH_ADVERTISE) &&
                granted(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            // Older Android ties Bluetooth scanning to location.
            location
        },
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        exactAlarms = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
        background = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
    )
}

/** Asks for background access once; afterwards opens the list where it can be taken back. */
@SuppressLint("BatteryLife")
internal fun backgroundAccessIntent(context: Context, allowed: Boolean): Intent =
    if (allowed) {
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    } else {
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    }

/** Android shows its own confirmation before the tile is added. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun requestSosTile(context: Context, onResult: (String) -> Unit) {
    context.getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(context, SosTileService::class.java),
        "AGAP SOS",
        Icon.createWithResource(context, R.drawable.ic_tile_sos),
        ContextCompat.getMainExecutor(context)
    ) { result ->
        when (result) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> onResult("SOS button added to quick settings")
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> onResult("The SOS button is already there")
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> Unit
            else -> onResult("Your phone could not add it. Edit quick settings and drag in AGAP SOS.")
        }
    }
}
