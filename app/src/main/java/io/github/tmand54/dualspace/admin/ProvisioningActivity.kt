package io.github.tmand54.dualspace.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Build
import android.os.Bundle

/**
 * Started by Android inside the newly created space:
 * - `PROVISIONING_SUCCESSFUL` / `ADMIN_POLICY_COMPLIANCE`: finish setting the space up.
 * - `GET_PROVISIONING_MODE` (Android 10+): we only ever create a work profile.
 */
class ProvisioningActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            intent.action == DevicePolicyManager.ACTION_GET_PROVISIONING_MODE
        ) {
            setResult(
                RESULT_OK,
                Intent().putExtra(
                    DevicePolicyManager.EXTRA_PROVISIONING_MODE,
                    DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE,
                ),
            )
        } else {
            ProfileSetup.configure(this)
            setResult(RESULT_OK)
        }
        finish()
    }
}
