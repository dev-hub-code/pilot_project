package com.sealease.app.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sealease.app.MainActivity
import com.sealease.app.R
import com.sealease.app.SeaLeaseApp
import com.sealease.app.data.ApiException
import com.sealease.app.data.AppNotification
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.SessionState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** The alerts to ring for: unread ones not seen before. With nothing seen yet (just signed in) the old ones stay quiet. */
internal fun newAlerts(latest: List<AppNotification>, seen: Set<String>?): List<AppNotification> =
    if (seen == null) emptyList() else latest.filter { !it.read && it.id !in seen }

/**
 * Phone notifications, with the phone's notification sound, for alerts that arrive while the app is not on screen.
 * There is no push service: Android runs [AlertsWorker] about every 15 minutes (its shortest interval; later when the
 * phone saves battery), which asks the backend for new alerts. On screen, the app's own bell shows them instead.
 */
class PhoneAlerts(private val context: Context, private val api: SeaLeaseApi) {

    private val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    private val manager = NotificationManagerCompat.from(context)

    /** The signed-in app is on screen. */
    @Volatile
    var onScreen = false

    /** Starts the checks for the signed-in investor; does nothing when they already run. */
    fun start() {
        val work = PeriodicWorkRequestBuilder<AlertsWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, work)
    }

    /** Signed out: no more checks, and nothing of this account left on the phone. */
    fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        manager.cancelAll()
        prefs.edit { remove(SEEN).remove(USER) }
    }

    /** The investor has the app open and sees the bell: what is there now need not ring later. */
    suspend fun markSeen(userId: String) {
        remember(userId, api.notifications().content)
        manager.cancelAll()
    }

    /** Rings for alerts that are new since the last look. */
    suspend fun check(userId: String) {
        val latest = api.notifications().content
        val seen = if (prefs.getString(USER, null) == userId) prefs.getStringSet(SEEN, null) else null
        val fresh = newAlerts(latest, seen)
        remember(userId, latest)
        if (!onScreen) show(fresh)
    }

    private fun remember(userId: String, latest: List<AppNotification>) =
        prefs.edit { putString(USER, userId).putStringSet(SEEN, latest.map { it.id }.toSet()) }

    val allowed: Boolean get() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Android lets the checks run on time; otherwise it may hold them back for hours when the app is seldom opened. */
    val unrestricted: Boolean get() =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Asking for permission again does nothing once Android stops showing the question: then only Settings helps. */
    val canAsk: Boolean get() = Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** True once: the first time, the app asks for the permission by itself. */
    fun askFirstTime(): Boolean = canAsk && !prefs.getBoolean(ASKED, false).also { prefs.edit { putBoolean(ASKED, true) } }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    // The app is installed from the website; app stores restrict this request.
    @SuppressLint("BatteryLife")
    fun unrestrictedIntent(): Intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())

    /** Alerts ring with the phone's own notification sound; the investor can change it in Android's settings. */
    fun createChannel() = manager.createNotificationChannel(
        NotificationChannel(CHANNEL, "Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Investments, payments, withdrawals, verification and support replies"
            enableVibration(true)
        },
    )

    @SuppressLint("MissingPermission") // Checked by allowed.
    private fun show(alerts: List<AppNotification>) {
        if (alerts.isEmpty() || !allowed) return
        // Oldest first, so the newest ends on top.
        alerts.reversed().forEach { n ->
            manager.notify(n.id, 0, builder().setContentTitle(n.title).setContentText(n.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.body)).setContentIntent(open(n))
                // A locked phone shows that there is an alert, not what it says.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(builder().setContentTitle("You have a new alert").build())
                .build())
        }
        if (alerts.size > 1) {
            manager.notify(SUMMARY, 0, builder().setContentTitle("${alerts.size} new alerts").setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).build())
        }
    }

    private fun builder() = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification).setColor(context.getColor(R.color.brand))
        .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_STATUS)
        .setGroup(CHANNEL).setAutoCancel(true)

    private fun open(n: AppNotification): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_ID, n.id).putExtra(EXTRA_LINK, n.link)
        return PendingIntent.getActivity(context, n.id.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val EXTRA_ID = "alert-id"
        const val EXTRA_LINK = "alert-link"
        private const val WORK = "alerts"
        private const val CHANNEL = "alerts"
        private const val SUMMARY = "summary"
        private const val SEEN = "seen"
        private const val USER = "user"
        private const val ASKED = "asked"
    }
}

/** One background look for new alerts, with the app's own session (Android starts the app's process for it). */
class AlertsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as SeaLeaseApp
        // The process may have been started for this: wait for the saved session. Offline then: try again now.
        if (settled(app) == SessionState.Unreachable) app.session.restore()
        val user = (settled(app) as? SessionState.SignedIn)?.user ?: return Result.success()
        if (app.alerts.onScreen) return Result.success()
        try {
            app.alerts.check(user.id)
        } catch (_: ApiException) {
            // The next run looks again; what was missed is still new then.
        }
        return Result.success()
    }

    private suspend fun settled(app: SeaLeaseApp) = withTimeoutOrNull(60_000) { app.session.state.first { it != SessionState.Starting } }
}
