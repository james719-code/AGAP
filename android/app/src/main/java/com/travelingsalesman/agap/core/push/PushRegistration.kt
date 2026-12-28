package com.travelingsalesman.agap.core.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.travelingsalesman.agap.data.local.AuthTokenManager
import com.travelingsalesman.agap.data.remote.AuthApiService
import com.travelingsalesman.agap.data.remote.dto.PushRegistrationDto
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

/** What AGAP asks of Firebase. */
interface PushProvider {
    /** Firebase answers in [PushMessagingService.onRegistered]. */
    fun register()
    fun unregister()
}

/** Does nothing in a build without the Firebase settings file. */
class FirebasePush @Inject constructor(@ApplicationContext private val context: Context) : PushProvider {
    override fun register() = withFirebase { it.register() }
    override fun unregister() = withFirebase { it.unregister() }

    private fun withFirebase(action: (FirebaseMessaging) -> Unit) {
        if (FirebaseApp.getApps(context).isNotEmpty()) action(FirebaseMessaging.getInstance())
    }
}

/** Tells the server which phone to ring for a responder. The server forgets it when they sign out. */
@Singleton
class PushRegistration internal constructor(
    private val authTokenManager: AuthTokenManager,
    private val api: AuthApiService,
    private val push: PushProvider
) {
    @Inject
    constructor(authTokenManager: AuthTokenManager, api: AuthApiService, push: FirebasePush) :
        this(authTokenManager, api, push as PushProvider)

    /** The server was told with this token. A new one can be another session, so the server is told again. */
    @Volatile
    private var toldWith: String? = null

    /** Call this often: it does nothing when the server already knows this phone. */
    suspend fun ensure() {
        if (isResponder() && authTokenManager.getAuthToken() != toldWith) push.register()
    }

    /** When this fails, the next [ensure] tries again. */
    suspend fun tellServer(installationId: String) {
        if (!isResponder()) return
        val token = authTokenManager.getAuthToken() ?: return
        try {
            val response = api.registerForPush(PushRegistrationDto(installationId))
            // 404 means that this server has no push.
            if (response.isSuccessful || response.code() == 404) toldWith = token
            else Timber.w("Push registration failed: HTTP ${response.code()}")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            Timber.w(e, "Push registration could not reach the server")
        }
    }

    /** Someone who signed out without a connection is still known to the server, so their tasks keep coming here. */
    suspend fun stopIfUnused() {
        if (!isResponder()) push.unregister()
    }

    private suspend fun isResponder() = authTokenManager.userRole.first()?.uppercase() == "RESPONDER"
}
