package io.github.tmand54.dualspace.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.UserManager
import android.util.Log
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.space.SpaceProtocol

/** One-time (and idempotent) configuration of the space, run by the copy of the app inside it. */
object ProfileSetup {
    private const val TAG = "ProfileSetup"

    /** Must match the activity-alias in AndroidManifest.xml (resolved against the namespace). */
    const val LAUNCHER_ALIAS = "io.github.tmand54.dualspace.Launcher"

    fun isSpaceOwner(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isProfileOwnerApp(context.packageName)

    /** Does nothing unless this copy of the app is the owner of the space. */
    fun configure(context: Context) {
        if (!isSpaceOwner(context)) return
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = SpaceAdminReceiver.component(context)

        runCatching { dpm.setProfileName(admin, context.getString(R.string.space_name)) }
        runCatching { dpm.setOrganizationName(admin, context.getString(R.string.app_name)) }

        // Let the personal copy of the app reach ProfileCommandActivity in here. Clearing first keeps
        // the list exact across updates; it only removes filters this app added.
        runCatching {
            dpm.clearCrossProfileIntentFilters(admin)
            val filter = IntentFilter().apply {
                SpaceProtocol.COMMANDS.forEach { addAction(SpaceProtocol.action(context, it)) }
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm.addCrossProfileIntentFilter(admin, filter, DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED)
        }.onFailure { Log.w(TAG, "Could not add cross-profile filters", it) }

        // Apps the user installed are copied in with the package installer, which this restriction
        // would block on some devices.
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES) }

        // People always open the app from their personal apps, so hide the icon inside the space.
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, LAUNCHER_ALIAS),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }

        // Required once provisioning is done, or the space never becomes usable.
        runCatching { dpm.setProfileEnabled(admin) }
            .onFailure { Log.w(TAG, "Could not enable the profile", it) }
    }
}
