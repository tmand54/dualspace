package io.github.tmand54.dualspace.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * The device-admin component that makes this app the owner of the space (an Android managed
 * profile). It only ever has power inside the space, never over the personal profile.
 */
class SpaceAdminReceiver : DeviceAdminReceiver() {

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        ProfileSetup.configure(context)
    }

    override fun onEnabled(context: Context, intent: Intent) {
        ProfileSetup.configure(context)
    }

    companion object {
        fun component(context: Context) = ComponentName(context, SpaceAdminReceiver::class.java)
    }
}

/** Re-applies the space configuration after an update, e.g. when a new version adds commands. */
class UpgradeReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) ProfileSetup.configure(context)
    }
}
