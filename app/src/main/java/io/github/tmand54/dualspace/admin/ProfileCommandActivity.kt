package io.github.tmand54.dualspace.admin

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.space.SpaceProtocol
import io.github.tmand54.dualspace.ui.theme.TwinSpaceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Runs inside the space and carries out one command from the personal copy of the app (see
 * [SpaceProtocol]), then returns the outcome as its activity result.
 *
 * Adding an app tries, in order:
 * 1. un-hiding it, if it was removed from the space before (system apps are hidden, not deleted);
 * 2. re-enabling it, for preinstalled system apps;
 * 3. `installExistingPackage`, which Android only allows when the space is affiliated with a
 *    device owner (rare on personal phones);
 * 4. installing the same APK files with the package installer. This is the usual route for apps
 *    from the Play Store; Android asks the user to confirm each install.
 *
 * Updates need no work: Android updates an app for every profile it is installed in.
 */
class ProfileCommandActivity : ComponentActivity() {

    private val dpm by lazy { getSystemService(DevicePolicyManager::class.java) }
    private val admin by lazy { SpaceAdminReceiver.component(this) }
    private val statusAction by lazy { "$packageName.action.PACKAGE_STATUS" }
    private val handler = Handler(Looper.getMainLooper())

    private val done = ArrayList<String>()
    private val failed = ArrayList<String>()
    private val pendingInstalls = ArrayDeque<Pair<String, List<String>>>()

    /** The package an install/uninstall session is running for, and what to do when it ends. */
    private var current: String? = null
    private var currentSessionId = -1
    private var afterCurrent: () -> Unit = {}
    private var waitingForUser = false
    private var finished = false

    private var receiverRegistered = false
    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onPackageStatus(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WorkingIndicator() }
        // If something stalls, the user can always back out; report what happened so far.
        onBackPressedDispatcher.addCallback(this) { finishWithResult() }

        if (!ProfileSetup.isSpaceOwner(this)) {
            finishWithResult(SpaceProtocol.ERROR_NOT_IN_SPACE)
            return
        }
        when (SpaceProtocol.commandOf(this, intent.action)) {
            SpaceProtocol.PING -> finishWithResult()
            SpaceProtocol.CLONE_APPS -> cloneApps()
            SpaceProtocol.REMOVE_APP -> removeApp()
            SpaceProtocol.DESTROY_SPACE -> destroySpace()
            else -> finishWithResult(SpaceProtocol.ERROR_BAD_REQUEST)
        }
    }

    override fun onResume() {
        super.onResume()
        if (waitingForUser) {
            // Back from Android's confirmation screen. The outcome normally arrives as a broadcast;
            // if the session vanished without one (seen on some devices when the user cancels),
            // treat it as cancelled so we never hang.
            waitingForUser = false
            val session = currentSessionId
            handler.postDelayed({
                if (current != null && currentSessionId == session &&
                    (session < 0 || packageManager.packageInstaller.getSessionInfo(session) == null)
                ) {
                    endCurrent(success = false)
                }
            }, CONFIRMATION_GRACE_MS)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (receiverRegistered) unregisterReceiver(statusReceiver)
        super.onDestroy()
    }

    // ───────────────────────── Commands ─────────────────────────

    private fun cloneApps() {
        val packages = intent.getStringArrayListExtra(SpaceProtocol.EXTRA_PACKAGES).orEmpty()
        val system = intent.getStringArrayListExtra(SpaceProtocol.EXTRA_SYSTEM_PACKAGES).orEmpty().toSet()
        val apkPaths = intent.getBundleExtra(SpaceProtocol.EXTRA_APK_PATHS)
        if (packages.isEmpty()) return finishWithResult(SpaceProtocol.ERROR_BAD_REQUEST)

        for (pkg in packages) {
            if (pkg == packageName) continue
            if (enableExisting(pkg, pkg in system)) {
                done += pkg
                continue
            }
            val paths = apkPaths?.getStringArray(pkg)?.toList().orEmpty()
            if (paths.isEmpty()) failed += pkg else pendingInstalls.addLast(pkg to paths)
        }
        installNext()
    }

    /** Steps 1–3 from the class comment. True once the app is usable in the space. */
    private fun enableExisting(pkg: String, isSystem: Boolean): Boolean {
        runCatching { if (dpm.isApplicationHidden(admin, pkg)) dpm.setApplicationHidden(admin, pkg, false) }
        if (isInstalledHere(pkg)) return true
        if (isSystem) {
            runCatching { dpm.enableSystemApp(admin, pkg) }
            if (isInstalledHere(pkg)) return true
        }
        val installed = runCatching { dpm.installExistingPackage(admin, pkg) }.getOrDefault(false)
        return installed || isInstalledHere(pkg)
    }

    /** Installed for this profile and not disabled, i.e. it will show up and open. */
    private fun isInstalledHere(pkg: String): Boolean = try {
        packageManager.getApplicationInfo(pkg, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Step 4: copy the APKs the personal profile is using into an install session here. */
    private fun installNext() {
        val (pkg, paths) = pendingInstalls.removeFirstOrNull() ?: return finishWithResult()
        startOperation(pkg) { installNext() }
        lifecycleScope.launch {
            val sessionId = withContext(Dispatchers.IO) {
                runCatching { commitInstallSession(pkg, paths) }
                    .onFailure { Log.w(TAG, "Install of $pkg failed", it) }
                    .getOrNull()
            }
            // The status broadcast may already have moved us on to the next app.
            if (current != pkg) return@launch
            if (sessionId == null) endCurrent(success = false) else currentSessionId = sessionId
        }
    }

    private fun commitInstallSession(pkg: String, paths: List<String>): Int {
        val installer = packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(pkg)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                paths.forEachIndexed { index, path ->
                    val file = File(path)
                    file.inputStream().use { input ->
                        session.openWrite("part$index.apk", 0, file.length()).use { output ->
                            input.copyTo(output, COPY_BUFFER)
                            session.fsync(output)
                        }
                    }
                }
                session.commit(statusSender(sessionId))
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
        return sessionId
    }

    private fun removeApp() {
        val pkg = intent.getStringExtra(SpaceProtocol.EXTRA_PACKAGE)
            ?: return finishWithResult(SpaceProtocol.ERROR_BAD_REQUEST)
        val isSystem = intent.getBooleanExtra(SpaceProtocol.EXTRA_IS_SYSTEM, false)

        // System apps cannot be uninstalled from a profile, only hidden.
        if (isSystem) {
            hide(pkg)
            return finishWithResult()
        }
        startOperation(pkg) { finishWithResult() }
        try {
            packageManager.packageInstaller.uninstall(pkg, statusSender(UNINSTALL_REQUEST))
        } catch (e: Exception) {
            Log.w(TAG, "Uninstall of $pkg failed, hiding it instead", e)
            current = null
            hide(pkg)
            finishWithResult()
        }
    }

    private fun hide(pkg: String) {
        val hidden = runCatching { dpm.setApplicationHidden(admin, pkg, true) }.getOrDefault(false)
        if (hidden) done += pkg else failed += pkg
    }

    private fun destroySpace() {
        finishWithResult()
        // Removes the managed profile (and only it) with everything inside.
        @Suppress("DEPRECATION")
        runCatching { dpm.wipeData(0) }.onFailure { Log.e(TAG, "Could not delete the space", it) }
    }

    // ─────────────────── Install / uninstall sessions ───────────────────

    private fun startOperation(pkg: String, then: () -> Unit) {
        ensureStatusReceiver()
        current = pkg
        currentSessionId = -1
        afterCurrent = then
    }

    private fun endCurrent(success: Boolean) {
        val pkg = current ?: return
        if (success) done += pkg else failed += pkg
        current = null
        afterCurrent()
    }

    private fun ensureStatusReceiver() {
        if (receiverRegistered) return
        ContextCompat.registerReceiver(
            this, statusReceiver, IntentFilter(statusAction), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun statusSender(requestCode: Int): IntentSender {
        val intent = Intent(statusAction).setPackage(packageName)
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            .intentSender
    }

    // The confirmation intent comes from the system package installer, through our own
    // not-exported receiver; launching it is the documented way to ask the user.
    @SuppressLint("UnsafeIntentLaunch")
    private fun onPackageStatus(result: Intent) {
        if (current == null) return
        when (result.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(result, Intent.EXTRA_INTENT, Intent::class.java)
                try {
                    startActivity(confirm ?: return endCurrent(success = false))
                    waitingForUser = true
                } catch (_: ActivityNotFoundException) {
                    endCurrent(success = false)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> endCurrent(success = true)
            else -> {
                Log.w(TAG, "$current: ${result.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                endCurrent(success = false)
            }
        }
    }

    private fun finishWithResult(error: String? = null) {
        if (finished) return
        finished = true
        current?.let { failed += it }
        failed += pendingInstalls.map { it.first }
        setResult(
            RESULT_OK,
            Intent()
                .putStringArrayListExtra(SpaceProtocol.EXTRA_DONE, done)
                .putStringArrayListExtra(SpaceProtocol.EXTRA_FAILED, failed)
                .putExtra(SpaceProtocol.EXTRA_ERROR, error),
        )
        finish()
    }

    private companion object {
        const val TAG = "ProfileCommand"
        const val UNINSTALL_REQUEST = Int.MAX_VALUE
        const val COPY_BUFFER = 1 shl 16
        const val CONFIRMATION_GRACE_MS = 8_000L
    }
}

@androidx.compose.runtime.Composable
private fun WorkingIndicator() {
    TwinSpaceTheme {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) {
            Surface(shape = MaterialTheme.shapes.large, tonalElevation = 6.dp, shadowElevation = 6.dp) {
                Row(
                    Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.working_in_space), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
