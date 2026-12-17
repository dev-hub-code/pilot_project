package com.sealease.app

import android.app.Application
import android.util.Log
import com.sealease.app.alerts.PhoneAlerts
import com.sealease.app.data.ApiClient
import com.sealease.app.data.KeystoreTokenStore
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.data.SessionState
import com.sealease.app.updates.AppUpdates
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Holds the app's single API client and session. */
class SeaLeaseApp : Application() {

    lateinit var api: SeaLeaseApi
        private set
    lateinit var session: Session
        private set
    /** Updates for the app installed from the website. */
    lateinit var updates: AppUpdates
        private set

    /** Phone notifications for alerts that arrive while the app is closed. */
    lateinit var alerts: PhoneAlerts
        private set

    override fun onCreate() {
        super.onCreate()
        lateinit var ended: () -> Unit
        val client = ApiClient(
            BuildConfig.API_URL, KeystoreTokenStore(this), onSessionEnded = { ended() },
            log = { message, error -> if (BuildConfig.DEBUG) Log.w("SeaLeaseApi", message, error) },
        )
        api = SeaLeaseApi(client)
        session = Session(api, client)
        ended = session::sessionEnded
        updates = AppUpdates(this)
        alerts = PhoneAlerts(this, api).apply { createChannel() }
        MainScope().launch {
            session.state.collect {
                if (it is SessionState.SignedIn) alerts.start() else if (it is SessionState.SignedOut) alerts.stop()
            }
        }
        // Once per launch of the app, not per screen rotation.
        MainScope().launch { session.restore() }
    }
}
