package io.github.tmand54.dualspace.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.lock.AppLock
import io.github.tmand54.dualspace.space.AppEntry
import io.github.tmand54.dualspace.space.CloneShortcuts
import io.github.tmand54.dualspace.space.SpaceProtocol
import io.github.tmand54.dualspace.space.SpaceRepository
import io.github.tmand54.dualspace.space.SpaceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SpaceViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val space: SpaceState = SpaceState.Loading,
        val apps: List<AppEntry> = emptyList(),
        /** Personal apps that can be added; null while loading. */
        val candidates: List<AppEntry>? = null,
        /** What the app is busy doing, shown as a progress bar; null when idle. */
        @param:StringRes val busy: Int? = null,
    )

    sealed interface Event {
        data class Message(val text: String) : Event
        data class StartForResult(val intent: Intent) : Event
    }

    /** The cross-profile request whose activity result we are waiting for. */
    private sealed interface Pending {
        data object Provision : Pending
        data class Clone(val labels: Map<String, String>) : Pending
        data class Remove(val app: AppEntry) : Pending
        data object Destroy : Pending
        data object Wake : Pending
    }

    private val app get() = getApplication<Application>()
    val repository = SpaceRepository(application)

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var pending: Pending? = null
    private var refreshJob: Job? = null

    private val launcherApps = application.getSystemService(LauncherApps::class.java)
    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh()
        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
    }

    init {
        launcherApps.registerCallback(packageCallback, Handler(Looper.getMainLooper()))
        refresh()
    }

    override fun onCleared() {
        launcherApps.unregisterCallback(packageCallback)
    }

    // ───────────────────────── Reading ─────────────────────────

    /** Reloads the space state and its apps. Bursts of calls are coalesced. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(REFRESH_DEBOUNCE_MS)
            val (space, apps) = withContext(Dispatchers.IO) {
                val space = repository.state()
                space to if (space is SpaceState.Ready) repository.spaceApps(space.user) else emptyList()
            }
            _ui.update { it.copy(space = space, apps = apps) }
        }
    }

    fun loadCandidates() {
        _ui.update { it.copy(candidates = null) }
        viewModelScope.launch {
            val candidates = withContext(Dispatchers.IO) {
                val inSpace = repository.spaceUser()?.let { user ->
                    repository.spaceApps(user).mapTo(HashSet()) { it.packageName }
                }.orEmpty()
                repository.personalApps(inSpace)
            }
            _ui.update { it.copy(candidates = candidates) }
        }
    }

    // ───────────────────────── Actions ─────────────────────────

    fun createSpace() {
        // Android's setup screens take over; don't lock the app while the user is in them.
        AppLock.get(app).keepUnlockedOnNextExit()
        start(Pending.Provision, repository.provisioningIntent(), R.string.busy_creating)
    }

    fun clone(apps: List<AppEntry>) {
        if (apps.isEmpty()) return
        sendCommand(SpaceProtocol.CLONE_APPS, Pending.Clone(apps.associate { it.packageName to it.label }), R.string.busy_adding) {
            putStringArrayListExtra(SpaceProtocol.EXTRA_PACKAGES, ArrayList(apps.map { it.packageName }))
            putStringArrayListExtra(
                SpaceProtocol.EXTRA_SYSTEM_PACKAGES,
                ArrayList(apps.filter { it.isSystem }.map { it.packageName }),
            )
            putExtra(
                SpaceProtocol.EXTRA_APK_PATHS,
                Bundle().apply {
                    apps.filterNot { it.isSystem }.forEach { putStringArray(it.packageName, it.apkPaths.toTypedArray()) }
                },
            )
        }
    }

    fun remove(entry: AppEntry) {
        sendCommand(SpaceProtocol.REMOVE_APP, Pending.Remove(entry), R.string.busy_removing) {
            putExtra(SpaceProtocol.EXTRA_PACKAGE, entry.packageName)
            putExtra(SpaceProtocol.EXTRA_IS_SYSTEM, entry.isSystem)
        }
    }

    fun destroySpace() {
        sendCommand(SpaceProtocol.DESTROY_SPACE, Pending.Destroy, R.string.busy_deleting) {}
    }

    fun resume() {
        val space = _ui.value.space as? SpaceState.Ready ?: return
        if (repository.setPaused(space.user, paused = false)) {
            refresh()
        } else {
            // Starting anything in a paused space makes Android offer to turn it back on.
            sendCommand(SpaceProtocol.PING, Pending.Wake, busy = null) {}
        }
    }

    fun launch(entry: AppEntry) {
        if (!repository.launch(entry.component, entry.user)) message(app.getString(R.string.msg_launch_failed, entry.label))
    }

    fun openAppInfo(entry: AppEntry) {
        if (!repository.openAppInfo(entry)) message(app.getString(R.string.msg_app_info_failed))
    }

    fun pinShortcut(entry: AppEntry) {
        if (!CloneShortcuts.requestPin(app, repository, entry)) message(app.getString(R.string.msg_shortcut_unsupported))
    }

    fun message(@StringRes text: Int) = message(app.getString(text))

    private fun message(text: String) {
        _events.trySend(Event.Message(text))
    }

    // ───────────────────── Cross-profile requests ─────────────────────

    private fun sendCommand(command: String, request: Pending, @StringRes busy: Int?, extras: Intent.() -> Unit) {
        val intent = repository.commandIntent(command)
        if (intent == null) {
            message(app.getString(R.string.msg_space_unreachable))
            refresh()
            return
        }
        start(request, intent.apply(extras), busy)
    }

    private fun start(request: Pending, intent: Intent, @StringRes busy: Int?) {
        pending = request
        _ui.update { it.copy(busy = busy) }
        _events.trySend(Event.StartForResult(intent))
    }

    /** The intent from [Event.StartForResult] could not be started at all. */
    fun onStartFailed() {
        val request = pending.also { pending = null }
        _ui.update { it.copy(busy = null) }
        message(
            app.getString(if (request == Pending.Provision) R.string.msg_provisioning_unavailable else R.string.msg_space_unreachable),
        )
    }

    fun onActivityResult(resultCode: Int, data: Intent?) {
        val request = pending.also { pending = null }
        _ui.update { it.copy(busy = null) }

        val error = data?.getStringExtra(SpaceProtocol.EXTRA_ERROR)
        val done = data?.getStringArrayListExtra(SpaceProtocol.EXTRA_DONE).orEmpty()
        val failed = data?.getStringArrayListExtra(SpaceProtocol.EXTRA_FAILED).orEmpty()
        val reached = resultCode == Activity.RESULT_OK && data != null && error == null

        when (request) {
            Pending.Provision ->
                if (resultCode == Activity.RESULT_OK) waitForSpace() else message(app.getString(R.string.msg_setup_cancelled))

            is Pending.Clone -> when {
                !reached -> message(app.getString(R.string.msg_space_unreachable))
                failed.isEmpty() -> message(app.resources.getQuantityString(R.plurals.msg_added, done.size, done.size))
                else -> message(
                    app.getString(R.string.msg_add_failed, failed.joinToString { request.labels[it] ?: it }),
                )
            }

            is Pending.Remove -> when {
                !reached -> message(app.getString(R.string.msg_space_unreachable))
                request.app.packageName in done -> {
                    CloneShortcuts.disable(app, repository, request.app)
                    message(app.getString(R.string.msg_removed, request.app.label))
                }
                else -> message(app.getString(R.string.msg_remove_failed, request.app.label))
            }

            Pending.Destroy ->
                if (reached) waitForSpaceRemoval() else message(app.getString(R.string.msg_space_unreachable))

            Pending.Wake, null -> Unit
        }
        refresh()
    }

    /** After Android's setup finishes, the new profile takes a moment to show up. */
    private fun waitForSpace() {
        _ui.update { it.copy(busy = R.string.busy_finishing_setup) }
        viewModelScope.launch {
            repeat(POLL_ATTEMPTS) {
                val space = withContext(Dispatchers.IO) { repository.state() }
                if (space is SpaceState.Ready) {
                    _ui.update { it.copy(space = space, busy = null) }
                    message(app.getString(R.string.msg_space_ready))
                    refresh()
                    return@launch
                }
                delay(POLL_INTERVAL_MS)
            }
            _ui.update { it.copy(busy = null) }
            refresh()
        }
    }

    private fun waitForSpaceRemoval() {
        _ui.update { it.copy(busy = R.string.busy_deleting) }
        viewModelScope.launch {
            repeat(POLL_ATTEMPTS) {
                val space = withContext(Dispatchers.IO) { repository.state() }
                if (space !is SpaceState.Ready) {
                    _ui.update { it.copy(space = space, apps = emptyList(), busy = null) }
                    message(app.getString(R.string.msg_space_deleted))
                    return@launch
                }
                delay(POLL_INTERVAL_MS)
            }
            _ui.update { it.copy(busy = null) }
            refresh()
        }
    }

    private companion object {
        const val REFRESH_DEBOUNCE_MS = 120L
        const val POLL_ATTEMPTS = 30
        const val POLL_INTERVAL_MS = 1_000L
    }
}
