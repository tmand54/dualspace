package io.github.tmand54.dualspace.space

import android.content.Context

/**
 * The small protocol between the two copies of the app.
 *
 * The copy in the personal profile (the one with the UI) sends one of these commands through
 * Android's cross-profile intent forwarder. The copy inside the space, which is the profile owner
 * there, carries it out in [io.github.tmand54.dualspace.admin.ProfileCommandActivity] and replies
 * with an activity result.
 */
object SpaceProtocol {
    /** Does nothing; starting it wakes a paused space (Android asks the user to turn it on). */
    const val PING = "PING"

    /** Adds apps to the space. Extras: [EXTRA_PACKAGES], [EXTRA_SYSTEM_PACKAGES], [EXTRA_APK_PATHS]. */
    const val CLONE_APPS = "CLONE_APPS"

    /** Removes one app from the space. Extras: [EXTRA_PACKAGE], [EXTRA_IS_SYSTEM]. */
    const val REMOVE_APP = "REMOVE_APP"

    /** Deletes the whole space, with every app and all data in it. */
    const val DESTROY_SPACE = "DESTROY_SPACE"

    val COMMANDS = listOf(PING, CLONE_APPS, REMOVE_APP, DESTROY_SPACE)

    /** ArrayList<String>: packages to add. */
    const val EXTRA_PACKAGES = "packages"

    /** ArrayList<String>: the subset of [EXTRA_PACKAGES] that are preinstalled system apps. */
    const val EXTRA_SYSTEM_PACKAGES = "system_packages"

    /** Bundle mapping a package name to its APK paths (base + splits), for apps the user installed. */
    const val EXTRA_APK_PATHS = "apk_paths"

    /** String: the package to remove. */
    const val EXTRA_PACKAGE = "package"

    /** Boolean: whether [EXTRA_PACKAGE] is a system app (those are hidden rather than uninstalled). */
    const val EXTRA_IS_SYSTEM = "is_system"

    /** Result, ArrayList<String>: packages the command succeeded for. */
    const val EXTRA_DONE = "done"

    /** Result, ArrayList<String>: packages the command failed for. */
    const val EXTRA_FAILED = "failed"

    /** Result, String: set when the command could not run at all. */
    const val EXTRA_ERROR = "error"

    const val ERROR_NOT_IN_SPACE = "not_in_space"
    const val ERROR_BAD_REQUEST = "bad_request"

    fun action(context: Context, command: String): String = "${prefix(context)}$command"

    /** The command named by [action], or null if it is not one of ours. */
    fun commandOf(context: Context, action: String?): String? {
        val prefix = prefix(context)
        if (action == null || !action.startsWith(prefix)) return null
        return action.substring(prefix.length).takeIf { it in COMMANDS }
    }

    private fun prefix(context: Context) = "${context.packageName}.action."
}
