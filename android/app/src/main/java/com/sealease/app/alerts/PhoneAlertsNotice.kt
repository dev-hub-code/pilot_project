package com.sealease.app.alerts

import android.Manifest
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.sealease.app.SeaLeaseApp
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.Tone

/** What stops the phone from ringing for alerts, and the button that puts it right; nothing when all is well. */
@Composable
fun PhoneAlertsNotice() {
    val context = LocalContext.current
    val alerts = remember { (context.applicationContext as SeaLeaseApp).alerts }
    // Read again on coming back from Android's question or settings.
    var version by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { version++; onPauseOrDispose { } }
    val allowed = remember(version) { alerts.allowed }
    val unrestricted = remember(version) { alerts.unrestricted }
    fun open(intent: android.content.Intent) = try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        version++
        // Refused before, so Android may not even have asked: its settings are the only way left.
        if (!granted) open(alerts.settingsIntent())
    }
    when {
        !allowed -> Notice(Tone.WARNING) {
            Text("Your phone doesn't ring for new alerts. Turn on notifications to hear about them when SeaLease is closed.")
            TextButton(onClick = { if (alerts.canAsk) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else open(alerts.settingsIntent()) }) { Text("Turn on notifications") }
        }
        !unrestricted -> Notice(Tone.WARNING) {
            Text("To save battery, your phone may delay alerts for hours when SeaLease is closed.")
            TextButton(onClick = { open(alerts.unrestrictedIntent()) }) { Text("Allow in the background") }
        }
    }
}
