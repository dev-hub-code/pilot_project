package com.sealease.app

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import com.sealease.app.alerts.PhoneAlerts
import com.sealease.app.data.IncomingLinks
import com.sealease.app.data.SessionState
import com.sealease.app.payments.GatewayCheckout
import com.sealease.app.ui.SeaLeaseRoot
import com.sealease.app.updates.UpdateGate
import com.sealease.app.ui.theme.SeaLeaseTheme

private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

/** The app's one activity. It also receives the payment gateway's results, which the SDK reports to it. */
class MainActivity : ComponentActivity(), PaymentResultWithDataListener {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Financial and identity details: keep them out of screenshots and the recent-apps preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        val app = application as SeaLeaseApp
        // Opened from a link in an email (invitation, confirmation, password reset); not again after a rotation.
        if (savedInstanceState == null) intent?.let(::receive)
        // Android may have started the app earlier, offline, to look for alerts: connect now that it is opened.
        if (app.session.state.value == SessionState.Unreachable) lifecycleScope.launch { app.session.restore() }
        setContent {
            SeaLeaseTheme {
                // The theme's background (and text colour) behind every screen, the signed-out ones included: without it
                // they sit on the window's light background, with dark mode's light text.
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    UpdateGate(app.updates) { SeaLeaseRoot(app.session, app.api) }
                }
            }
        }
        askForLocalNetwork(app)
    }

    /**
     * Lan builds talk to the backend on the developer's computer, a local-network address that Android 17 lets apps
     * reach only with this permission. Once allowed, connect again (the first try at launch will have failed).
     */
    private fun askForLocalNetwork(app: SeaLeaseApp) {
        if (BuildConfig.BUILD_TYPE != "lan" || Build.VERSION.SDK_INT < 37) return
        if (checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) return
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) lifecycleScope.launch { app.session.restore() }
        }.launch(LOCAL_NETWORK)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** A link in an email, or a tapped phone notification. */
    private fun receive(intent: Intent) {
        IncomingLinks.receive(intent.data)
        intent.getStringExtra(PhoneAlerts.EXTRA_ID)?.let { IncomingLinks.receiveAlert(it, intent.getStringExtra(PhoneAlerts.EXTRA_LINK)) }
    }

    override fun onPaymentSuccess(razorpayPaymentId: String?, data: PaymentData?) = GatewayCheckout.onSuccess(data)

    override fun onPaymentError(code: Int, response: String?, data: PaymentData?) = GatewayCheckout.onError(code, response)
}
