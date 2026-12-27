package com.travelingsalesman.agap.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.travelingsalesman.agap.BuildConfig
import com.travelingsalesman.agap.core.checkin.CheckInManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Tells the server about a check-in timer change that could not be sent at once. */
@HiltWorker
class CheckInSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val checkInManager: CheckInManager
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = if (checkInManager.sync()) Result.success() else Result.retry()

    companion object {
        fun enqueue(context: Context) {
            if (BuildConfig.OFFLINE_TEST) return
            val request = OneTimeWorkRequestBuilder<CheckInSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build()
            // Replaced so that a new change does not wait out an old, long backoff.
            WorkManager.getInstance(context).enqueueUniqueWork("AgapCheckInSync", ExistingWorkPolicy.REPLACE, request)
        }
    }
}
