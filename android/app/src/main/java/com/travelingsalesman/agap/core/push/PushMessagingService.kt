package com.travelingsalesman.agap.core.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.travelingsalesman.agap.data.repository.NotificationRepository
import com.travelingsalesman.agap.worker.SyncWorker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.runBlocking

/**
 * Firebase starts this in the background, also while the phone sleeps. It keeps the phone awake only until
 * these methods return, so they wait for their work.
 */
@AndroidEntryPoint
class PushMessagingService : FirebaseMessagingService() {
    @Inject lateinit var notificationRepository: NotificationRepository
    @Inject lateinit var pushRegistration: PushRegistration

    override fun onRegistered(installationId: String) = runBlocking { pushRegistration.tellServer(installationId) }

    override fun onMessageReceived(message: RemoteMessage) {
        runBlocking {
            notificationRepository.receiveTask(message.data)
            pushRegistration.stopIfUnused()
        }
        // Saves the incident on this phone, for when the signal is gone.
        SyncWorker.enqueueEventDrivenSync(applicationContext)
    }

    /** Firebase dropped messages, for example because too many waited. */
    override fun onDeletedMessages() = SyncWorker.enqueueEventDrivenSync(applicationContext)
}
