package io.github.tmand54.dualspace.space

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.UserHandle
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.ui.CloneShortcutActivity

/** Home-screen shortcuts that open an app inside the space (through the app lock, if set). */
object CloneShortcuts {
    private const val EXTRA_COMPONENT = "component"
    private const val EXTRA_USER_SERIAL = "user_serial"

    data class Target(val component: ComponentName, val user: UserHandle)

    fun isSupported(context: Context): Boolean =
        context.getSystemService(ShortcutManager::class.java).isRequestPinShortcutSupported

    /** Asks the launcher to pin a shortcut; it shows its own confirmation. */
    fun requestPin(context: Context, repository: SpaceRepository, app: AppEntry): Boolean {
        val shortcuts = context.getSystemService(ShortcutManager::class.java)
        if (!shortcuts.isRequestPinShortcutSupported) return false
        val intent = Intent(context, CloneShortcutActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(EXTRA_COMPONENT, app.component.flattenToString())
            .putExtra(EXTRA_USER_SERIAL, repository.serialFor(app.user))
        val info = ShortcutInfo.Builder(context, id(repository, app))
            .setShortLabel(app.label)
            .setLongLabel(context.getString(R.string.shortcut_long_label, app.label))
            .setIcon(Icon.createWithBitmap(app.icon))
            .setIntent(intent)
            .build()
        return shortcuts.requestPinShortcut(info, null)
    }

    /** Greys out pinned shortcuts of an app that left the space. */
    fun disable(context: Context, repository: SpaceRepository, app: AppEntry) {
        runCatching {
            context.getSystemService(ShortcutManager::class.java).disableShortcuts(
                listOf(id(repository, app)),
                context.getString(R.string.shortcut_disabled, app.label),
            )
        }
    }

    fun parse(repository: SpaceRepository, intent: Intent): Target? {
        val component = intent.getStringExtra(EXTRA_COMPONENT)?.let(ComponentName::unflattenFromString) ?: return null
        val serial = intent.getLongExtra(EXTRA_USER_SERIAL, -1)
        val user = repository.userForSerial(serial) ?: return null
        return Target(component, user)
    }

    private fun id(repository: SpaceRepository, app: AppEntry) =
        "clone:${repository.serialFor(app.user)}:${app.component.flattenToShortString()}"
}
