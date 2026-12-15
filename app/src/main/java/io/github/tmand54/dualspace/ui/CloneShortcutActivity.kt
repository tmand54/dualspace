package io.github.tmand54.dualspace.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.lock.AppLock
import io.github.tmand54.dualspace.space.CloneShortcuts
import io.github.tmand54.dualspace.space.SpaceRepository
import io.github.tmand54.dualspace.ui.theme.TwinSpaceTheme

/** Opens an app in the space from a home-screen shortcut, asking for the PIN first if the lock is on. */
class CloneShortcutActivity : FragmentActivity() {

    private val repository by lazy { SpaceRepository(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = CloneShortcuts.parse(repository, intent)
        if (target == null) {
            Toast.makeText(this, R.string.msg_shortcut_broken, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val lock = AppLock.get(this)
        if (!lock.isLocked) {
            launch(target)
            return
        }
        enableEdgeToEdge()
        setContent {
            TwinSpaceTheme {
                LockScreen(onUnlocked = {
                    // The PIN opens this one app, not the whole of TwinSpace.
                    lock.lockNow()
                    launch(target)
                })
            }
        }
    }

    private fun launch(target: CloneShortcuts.Target) {
        if (!repository.launch(target.component, target.user)) {
            Toast.makeText(this, R.string.msg_shortcut_broken, Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
