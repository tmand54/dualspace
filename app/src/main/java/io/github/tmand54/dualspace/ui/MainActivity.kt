package io.github.tmand54.dualspace.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.tmand54.dualspace.lock.AppLock
import io.github.tmand54.dualspace.ui.theme.TwinSpaceTheme

/** The app's only screen-level activity (a [FragmentActivity] because the fingerprint prompt needs one). */
class MainActivity : FragmentActivity() {

    private val viewModel: SpaceViewModel by viewModels()

    /** Android announces the space being created, removed, paused or resumed. */
    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = viewModel.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TwinSpaceTheme { TwinSpaceApp(viewModel) }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
        }
        ContextCompat.registerReceiver(this, profileReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        viewModel.refresh()
    }

    override fun onStop() {
        unregisterReceiver(profileReceiver)
        if (!isChangingConfigurations) AppLock.get(this).onLeftApp()
        super.onStop()
    }
}
