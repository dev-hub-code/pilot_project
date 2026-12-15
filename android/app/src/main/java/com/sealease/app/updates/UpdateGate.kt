package com.sealease.app.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.sealease.app.BuildConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** How often the open app looks for a new release (on launch, and when it comes back to the screen after this). */
private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L

/** Where updating stands, once the user chose to update. */
private sealed interface Progress {
    data object Idle : Progress
    /** Android needs the user to allow SeaLease to install apps, once. */
    data object NeedsPermission : Progress
    data class Downloading(val fraction: Float) : Progress
    data class Ready(val apk: File) : Progress
    data class Failed(val message: String) : Progress
}

/** Lets a screen (Account) check for an update now; answers what it found, in words. */
val LocalCheckForUpdate = staticCompositionLocalOf<suspend () -> String> { { "Updates are not available in this build." } }

/**
 * Around the whole app: offers a newer release when there is one. An optional update is a dialog the user can put off
 * until the next launch; a required one (this version is below the release's minVersionCode) replaces the app until
 * it is installed. Updates are never installed silently: Android asks the user to confirm each one.
 */
@Composable
fun UpdateGate(updates: AppUpdates, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<UpdateStatus>(UpdateStatus.UpToDate) }
    var checkedAt by remember { mutableLongStateOf(0L) }
    var postponed by rememberSaveable { mutableStateOf(0) }
    var progress by remember { mutableStateOf<Progress>(Progress.Idle) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun checkIfDue(force: Boolean = false) {
        if (!updates.enabled) return
        val now = System.currentTimeMillis()
        if (!force && now - checkedAt < CHECK_EVERY_MS) return
        checkedAt = now
        scope.launch { status = updates.check() }
    }

    fun start(release: AppRelease) {
        if (!updates.canInstall()) {
            progress = Progress.NeedsPermission
            return
        }
        job?.cancel()
        progress = Progress.Downloading(0f)
        job = scope.launch {
            progress = try {
                val apk = updates.download(release) { f -> progress = Progress.Downloading(f) }
                updates.install(apk)
                Progress.Ready(apk)
            } catch (e: IOException) {
                Progress.Failed(e.message ?: "The download failed. Check your connection and try again.")
            }
        }
    }

    LifecycleResumeEffect(Unit) {
        checkIfDue()
        // Back from Settings, having allowed installs: carry on.
        val available = status as? UpdateStatus.Available
        if (progress == Progress.NeedsPermission && available != null && updates.canInstall()) start(available.release)
        onPauseOrDispose { }
    }

    val checkNow: suspend () -> String = {
        if (!updates.enabled) "Updates are not available in this build."
        else {
            checkedAt = System.currentTimeMillis()
            val found = updates.check()
            status = found
            postponed = 0
            when (found) {
                UpdateStatus.UpToDate -> "You have the latest version (${BuildConfig.VERSION_NAME})."
                is UpdateStatus.Available -> "Version ${found.release.versionName} is available."
            }
        }
    }

    val available = status as? UpdateStatus.Available
    when {
        available != null && available.required -> UpdateScreen(available.release, progress, onUpdate = { start(available.release) }, updates)
        else -> {
            CompositionLocalProvider(LocalCheckForUpdate provides checkNow) { content() }
            if (available != null && postponed != available.release.versionCode) {
                UpdateDialog(available.release, progress, updates,
                    onUpdate = { start(available.release) },
                    onLater = { postponed = available.release.versionCode; job?.cancel(); progress = Progress.Idle })
            }
        }
    }
}

@Composable
private fun ProgressText(progress: Progress, updates: AppUpdates, retry: () -> Unit) {
    when (progress) {
        Progress.Idle -> {}
        Progress.NeedsPermission -> {
            Text("Android needs your permission, once, for SeaLease to install its updates. Allow it on the next screen, then come back.",
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = updates::openInstallPermission) { Text("Open settings") }
        }
        is Progress.Downloading -> {
            Text("Downloading… ${(progress.fraction * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
        }
        is Progress.Ready -> {
            Text("Downloaded and checked. Confirm the installation when Android asks.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { updates.install(progress.apk) }) { Text("Install") }
        }
        is Progress.Failed -> {
            Text(progress.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = retry) { Text("Try again") }
        }
    }
}

@Composable
private fun Notes(release: AppRelease) {
    release.notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun UpdateDialog(release: AppRelease, progress: Progress, updates: AppUpdates, onUpdate: () -> Unit, onLater: () -> Unit) {
    val busy = progress is Progress.Downloading
    AlertDialog(
        onDismissRequest = { if (!busy) onLater() },
        title = { Text("SeaLease ${release.versionName} is available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You have ${BuildConfig.VERSION_NAME}.", style = MaterialTheme.typography.bodySmall)
                Notes(release)
                ProgressText(progress, updates, retry = onUpdate)
            }
        },
        confirmButton = {
            if (progress == Progress.Idle) TextButton(onClick = onUpdate) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = onLater) { Text(if (busy) "Cancel" else "Later") } },
    )
}

/** This version can no longer be used: the update comes first. */
@Composable
private fun UpdateScreen(release: AppRelease, progress: Progress, onUpdate: () -> Unit, updates: AppUpdates) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Text("Update SeaLease", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text("This version (${BuildConfig.VERSION_NAME}) is no longer supported. Install version ${release.versionName} to keep using SeaLease. Your account and investments are not affected.",
                style = MaterialTheme.typography.bodyLarge)
            Notes(release)
            ProgressText(progress, updates, retry = onUpdate)
            if (progress == Progress.Idle) Button(onClick = onUpdate, modifier = Modifier.fillMaxWidth()) { Text("Update now") }
        }
    }
}
