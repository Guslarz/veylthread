package com.guslarz.veylthread.android.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class AppUpdates(private val activity: ComponentActivity) {
    private val installed = activity.packageManager.getPackageInfo(activity.packageName, 0)
    private val enabled = !activity.packageName.endsWith(".debug") &&
        releaseVersionCode("v${installed.versionName}") == installed.longVersionCode
    private var lastCheck: Long? = null
    private var available by mutableStateOf<ReleaseUpdate?>(null)
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf<String?>(null)

    fun check(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val checkedRecently = lastCheck?.let { now - it < 3_600_000 } == true
        if (!enabled || busy || (!force && checkedRecently)) return
        lastCheck = now
        available = null
        runUpdate("Checking for updates…", "Couldn't check for updates.") {
            available = withContext(Dispatchers.IO) { checkRelease(installed.longVersionCode) }
            status = if (available == null) "Veylthread is up to date." else null
        }
    }

    private fun install(update: ReleaseUpdate) {
        if (busy) return
        if (!activity.packageManager.canRequestPackageInstalls()) {
            try {
                activity.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")),
                )
                status = "Allow installs from Veylthread, then tap Install again."
            } catch (_: ActivityNotFoundException) {
                status = "This device blocks installation from Veylthread."
            }
            return
        }
        runUpdate("Downloading Veylthread ${update.version}…", "Couldn't prepare the update.") {
            val file = withContext(Dispatchers.IO) { prepareApk(update) }
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                status = "Return to Settings → About and tap Install again."
                return@runUpdate
            }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
            activity.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            status = null
        }
    }

    private fun prepareApk(update: ReleaseUpdate): File {
        val directory = File(activity.cacheDir, "updates")
        directory.mkdirs()
        val file = File.createTempFile("update-", ".apk", directory)
        try {
            update.download(file)
            val apk = activity.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            if (apk == null || apk.packageName != activity.packageName ||
                apk.longVersionCode != releaseVersionCode("v${update.version}")
            ) {
                throw IOException("Downloaded APK does not match the installed app and release")
            }
            val verified = File(directory, "veylthread-${update.version}.apk")
            if (!file.renameTo(verified)) throw IOException("Couldn't save verified APK")
            directory.listFiles()?.filter { it != verified }?.forEach { it.delete() }
            return verified
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private fun runUpdate(progress: String, failure: String, action: suspend () -> Unit) {
        busy = true
        status = progress
        activity.lifecycleScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("VeylthreadUpdates", failure, error)
                status = failure
            } finally {
                busy = false
            }
        }
    }

    @Composable
    fun AboutContent() {
        Text("Installed version: ${installed.versionName ?: "Unknown"}")
        if (!enabled) return
        TextButton(onClick = { check(force = true) }, enabled = !busy) {
            Text("Check for updates")
        }
        status?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        available?.let { update ->
            TextButton(onClick = { install(update) }, enabled = !busy) {
                Text("Install Veylthread ${update.version}")
            }
        }
    }
}
