package com.travelingsalesman.agap.core.sos

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Quick settings tile that opens AGAP on the five emergency types. It is not silent and sends
 * nothing by itself. A locked phone asks to be unlocked first.
 */
@AndroidEntryPoint
class SosTileService : TileService() {

    @Inject
    lateinit var coordinator: SosCoordinator

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (isLocked) unlockAndRun(::openPicker) else openPicker()
    }

    // The Intent overload is only used before Android 14, where it is the supported one.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openPicker() {
        coordinator.requestPicker(SosCoordinator.TILE_PICKER_TIMEOUT_MS)
        // Same intent as the app icon, so an open AGAP comes back as it was.
        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
