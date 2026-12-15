package io.github.tmand54.dualspace.space

import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.CrossProfileApps
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.graphics.drawable.toBitmap
import io.github.tmand54.dualspace.admin.ProfileSetup
import io.github.tmand54.dualspace.admin.SpaceAdminReceiver
import kotlin.math.roundToInt

/** An app with a launcher icon, either in the personal profile or inside the space. */
data class AppEntry(
    val packageName: String,
    val component: ComponentName,
    val label: String,
    val user: UserHandle,
    val isSystem: Boolean,
    /** Base + split APKs; what the space installs when it cannot simply enable the app. */
    val apkPaths: List<String>,
    val icon: Bitmap,
) {
    val key: String get() = "$user/${component.flattenToShortString()}"
}

sealed interface SpaceState {
    data object Loading : SpaceState

    /** The device has no work-profile support at all (some Android Go and older OEM builds). */
    data object Unsupported : SpaceState

    /** Android refuses to create a profile, usually because one already exists. */
    data object Blocked : SpaceState

    data object NotCreated : SpaceState

    data class Ready(val user: UserHandle, val paused: Boolean) : SpaceState

    /** This copy of the app is the one running inside the space. */
    data object InsideSpace : SpaceState
}

/**
 * Everything the personal copy of the app needs to know about, or do to, the space. Reading and
 * launching apps works directly through [LauncherApps]; changes go through [commandIntent].
 */
class SpaceRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val crossProfileApps = context.getSystemService(CrossProfileApps::class.java)
    private val density = context.resources.displayMetrics.densityDpi
    private val iconSizePx = (ICON_DP * context.resources.displayMetrics.density).roundToInt()

    /** The space is the other profile this app is installed in (Android installs the owner there). */
    fun spaceUser(): UserHandle? = crossProfileApps.targetUserProfiles.firstOrNull()

    fun state(): SpaceState {
        if (ProfileSetup.isSpaceOwner(context)) return SpaceState.InsideSpace
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_MANAGED_USERS)) {
            return SpaceState.Unsupported
        }
        val user = spaceUser()
        return when {
            user != null -> SpaceState.Ready(user, paused = userManager.isQuietModeEnabled(user))
            dpm.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE) -> SpaceState.NotCreated
            else -> SpaceState.Blocked
        }
    }

    /** Apps inside the space, one entry per app. */
    fun spaceApps(user: UserHandle): List<AppEntry> =
        launcherApps.getActivityList(null, user)
            .filter { it.applicationInfo.packageName != context.packageName }
            .distinctBy { it.applicationInfo.packageName }
            .map { it.toEntry(user, badged = true) }
            .sortedWith(AppSearch.labelOrder { it.label })

    /** Personal apps that could be added to the space. */
    fun personalApps(excludePackages: Set<String>): List<AppEntry> {
        val me = Process.myUserHandle()
        return launcherApps.getActivityList(null, me)
            .filter {
                val pkg = it.applicationInfo.packageName
                pkg != context.packageName && pkg !in excludePackages
            }
            .distinctBy { it.applicationInfo.packageName }
            .map { it.toEntry(me, badged = false) }
            .sortedWith(AppSearch.labelOrder { it.label })
    }

    fun launch(component: ComponentName, user: UserHandle): Boolean = try {
        launcherApps.startMainActivity(component, user, null, null)
        true
    } catch (_: SecurityException) {
        false
    } catch (_: ActivityNotFoundException) {
        false
    }

    fun openAppInfo(app: AppEntry): Boolean = try {
        launcherApps.startAppDetailsActivity(app.component, app.user, null, null)
        true
    } catch (_: SecurityException) {
        false
    } catch (_: ActivityNotFoundException) {
        false
    }

    /**
     * Pauses or resumes the space. Android only lets the default launcher (or privileged apps) do
     * this directly, so it returns false when the system says no; resuming then falls back to a
     * [SpaceProtocol.PING], which makes Android ask the user to turn the space back on.
     */
    fun setPaused(user: UserHandle, paused: Boolean): Boolean = try {
        userManager.requestQuietModeEnabled(paused, user)
        true
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    fun userForSerial(serial: Long): UserHandle? = userManager.getUserForSerialNumber(serial)

    fun serialFor(user: UserHandle): Long = userManager.getSerialNumberForUser(user)

    /**
     * An intent that reaches [io.github.tmand54.dualspace.admin.ProfileCommandActivity] inside the
     * space, or null if the space cannot be reached.
     *
     * Our action resolves both to our own activity here and to Android's cross-profile forwarder
     * (because the space registered a cross-profile filter for it); we pin the forwarder.
     */
    fun commandIntent(command: String): Intent? {
        val intent = Intent(SpaceProtocol.action(context, command))
        val forwarder = context.packageManager.queryIntentActivities(intent, 0)
            .firstOrNull { it.activityInfo.packageName != context.packageName }
            ?: return null
        return intent.setComponent(ComponentName(forwarder.activityInfo.packageName, forwarder.activityInfo.name))
    }

    /** Asks Android to create the space, with this app as its owner. */
    fun provisioningIntent(): Intent =
        Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, SpaceAdminReceiver.component(context))
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_ENCRYPTION, true)

    private fun LauncherActivityInfo.toEntry(user: UserHandle, badged: Boolean): AppEntry {
        val info = applicationInfo
        val drawable = if (badged) getBadgedIcon(density) else getIcon(density)
        return AppEntry(
            packageName = info.packageName,
            component = componentName,
            label = label.toString(),
            user = user,
            isSystem = info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
            apkPaths = listOfNotNull(info.sourceDir) + info.splitSourceDirs.orEmpty(),
            icon = drawable.toBitmap(iconSizePx, iconSizePx),
        )
    }

    private companion object {
        const val ICON_DP = 56
    }
}
