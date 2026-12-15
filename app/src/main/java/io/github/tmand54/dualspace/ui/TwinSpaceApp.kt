package io.github.tmand54.dualspace.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.lock.AppLock
import io.github.tmand54.dualspace.lock.Biometrics
import io.github.tmand54.dualspace.space.SpaceState
import kotlinx.coroutines.launch

private enum class Screen { Home, AddApps, Settings, SetPin }

@Composable
fun TwinSpaceApp(viewModel: SpaceViewModel) {
    val context = LocalContext.current
    val lock = remember { AppLock.get(context) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val lockEnabled by lock.enabled.collectAsStateWithLifecycle()
    val unlocked by lock.unlocked.collectAsStateWithLifecycle()
    val biometricEnabled by lock.biometricEnabled.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.onActivityResult(it.resultCode, it.data)
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SpaceViewModel.Event.Message -> scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(event.text)
                }
                is SpaceViewModel.Event.StartForResult -> try {
                    launcher.launch(event.intent)
                } catch (_: ActivityNotFoundException) {
                    viewModel.onStartFailed()
                } catch (_: SecurityException) {
                    viewModel.onStartFailed()
                }
            }
        }
    }

    if (lockEnabled && !unlocked) {
        LockScreen(onUnlocked = {})
        return
    }

    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    BackHandler(enabled = screen != Screen.Home) {
        screen = if (screen == Screen.SetPin) Screen.Settings else Screen.Home
    }

    when (screen) {
        Screen.Home -> HomeScreen(
            state = state,
            lockEnabled = lockEnabled,
            snackbar = snackbar,
            actions = HomeActions(
                onCreateSpace = viewModel::createSpace,
                onAddApps = { screen = Screen.AddApps },
                onLaunch = viewModel::launch,
                onPinShortcut = viewModel::pinShortcut,
                onAppInfo = viewModel::openAppInfo,
                onRemove = viewModel::remove,
                onResume = viewModel::resume,
                onLockNow = lock::lockNow,
                onSettings = { screen = Screen.Settings },
            ),
        )

        Screen.AddApps -> {
            LaunchedEffect(Unit) { viewModel.loadCandidates() }
            AddAppsScreen(
                candidates = state.candidates,
                onBack = { screen = Screen.Home },
                onAdd = {
                    viewModel.clone(it)
                    screen = Screen.Home
                },
            )
        }

        Screen.Settings -> SettingsScreen(
            lockEnabled = lockEnabled,
            biometricEnabled = biometricEnabled,
            biometricAvailable = remember { Biometrics.isAvailable(context) },
            spaceReady = state.space is SpaceState.Ready,
            snackbar = snackbar,
            actions = SettingsActions(
                onBack = { screen = Screen.Home },
                onEnableLock = { screen = Screen.SetPin },
                onDisableLock = {
                    lock.disable()
                    viewModel.message(R.string.msg_lock_off)
                },
                onChangePin = { screen = Screen.SetPin },
                onBiometricChange = lock::setBiometricEnabled,
                onDeleteSpace = {
                    viewModel.destroySpace()
                    screen = Screen.Home
                },
            ),
        )

        Screen.SetPin -> SetPinScreen(
            onDone = {
                screen = Screen.Settings
                viewModel.message(R.string.msg_lock_on)
            },
            onCancel = { screen = Screen.Settings },
        )
    }
}
