package com.travelingsalesman.agap.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.travelingsalesman.agap.BuildConfig
import com.travelingsalesman.agap.core.bluetooth.BleMeshLog
import com.travelingsalesman.agap.core.bluetooth.BleMeshService
import com.travelingsalesman.agap.core.checkin.CheckInManager
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.worker.SyncWorker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Restores the emergency relay and persisted periodic sync after a device boot or app update.
 * The relay then repeats any SOS that is still open. Android sends the boot broadcast only
 * after the phone has been unlocked once. Alarms do not survive a restart, so the check-in
 * timer is also set again here.
 */
@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject
    lateinit var authTokenManager: AuthTokenManager

    @Inject
    lateinit var checkInManager: CheckInManager

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }

        val appContext = context.applicationContext
        val action = intent.action
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (!BuildConfig.OFFLINE_TEST) restore(appContext, action)
            } catch (e: Exception) {
                BleMeshLog.e("SERVICE_RESTORE_FAILED", error = e)
            }
            try {
                checkInManager.resume()
            } catch (e: Exception) {
                BleMeshLog.e("CHECK_IN_RESUME_FAILED", error = e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun restore(appContext: Context, action: String?) {
        // Same rule as opening the app: the relay runs only for a signed-in user.
        if (authTokenManager.getAuthToken().isNullOrBlank()) return
        SyncWorker.schedulePeriodicSync(appContext)

        if (BleMeshService.hasRequiredPermissions(appContext)) {
            BleMeshService.start(appContext)
            BleMeshLog.i("SERVICE_RESTORED_AFTER_SYSTEM_EVENT", "action" to action)
        } else {
            BleMeshLog.w("SERVICE_RESTORE_SKIPPED_MISSING_PERMISSION", "action" to action)
        }
    }
}
