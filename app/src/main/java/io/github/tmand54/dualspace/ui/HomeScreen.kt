package io.github.tmand54.dualspace.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.space.AppEntry
import io.github.tmand54.dualspace.space.CloneShortcuts
import io.github.tmand54.dualspace.space.SpaceState

class HomeActions(
    val onCreateSpace: () -> Unit,
    val onAddApps: () -> Unit,
    val onLaunch: (AppEntry) -> Unit,
    val onPinShortcut: (AppEntry) -> Unit,
    val onAppInfo: (AppEntry) -> Unit,
    val onRemove: (AppEntry) -> Unit,
    val onResume: () -> Unit,
    val onLockNow: () -> Unit,
    val onSettings: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: SpaceViewModel.UiState,
    lockEnabled: Boolean,
    snackbar: SnackbarHostState,
    actions: HomeActions,
) {
    var selected by remember { mutableStateOf<AppEntry?>(null) }
    var confirmRemove by remember { mutableStateOf<AppEntry?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (lockEnabled) {
                        IconButton(onClick = actions.onLockNow) {
                            Icon(Icons.Outlined.Lock, stringResource(R.string.action_lock_now))
                        }
                    }
                    IconButton(onClick = actions.onSettings) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            state.busy?.let { BusyBar(it) }
            when (val space = state.space) {
                SpaceState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                SpaceState.Unsupported -> InfoMessage(Icons.Outlined.ErrorOutline, R.string.unsupported_title, R.string.unsupported_body)
                SpaceState.Blocked -> InfoMessage(Icons.Outlined.ErrorOutline, R.string.blocked_title, R.string.blocked_body)
                SpaceState.InsideSpace -> InfoMessage(Icons.Outlined.Layers, R.string.inside_title, R.string.inside_body)
                SpaceState.NotCreated -> Onboarding(busy = state.busy != null, onCreate = actions.onCreateSpace)
                is SpaceState.Ready -> {
                    if (space.paused) PausedBanner(actions.onResume)
                    AppGrid(
                        apps = state.apps,
                        dimmed = space.paused,
                        onOpen = actions.onLaunch,
                        onOptions = { selected = it },
                        onAdd = actions.onAddApps,
                    )
                }
            }
        }
    }

    selected?.let { app ->
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            AppOptions(
                app = app,
                onAction = { action ->
                    selected = null
                    action(app)
                },
                onOpen = actions.onLaunch,
                onPinShortcut = actions.onPinShortcut,
                onAppInfo = actions.onAppInfo,
                onRemove = { confirmRemove = it },
            )
        }
    }

    confirmRemove?.let { app ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            icon = { Icon(Icons.Outlined.Delete, null) },
            title = { Text(stringResource(R.string.remove_title, app.label)) },
            text = {
                Text(stringResource(if (app.isSystem) R.string.remove_body_system else R.string.remove_body))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    actions.onRemove(app)
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun AppGrid(
    apps: List<AppEntry>,
    dimmed: Boolean,
    onOpen: (AppEntry) -> Unit,
    onOptions: (AppEntry) -> Unit,
    onAdd: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(88.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.home_header), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (apps.isEmpty()) R.string.home_empty_hint else R.string.home_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(apps, key = { it.key }, contentType = { "app" }) { app ->
            AppTile(app, dimmed, onClick = { onOpen(app) }, onLongClick = { onOptions(app) })
        }
        item(key = "add", contentType = "add") { AddTile(onAdd) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(app: AppEntry, dimmed: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val icon = remember(app.icon) { app.icon.asImageBitmap() }
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onLongClickLabel = stringResource(R.string.app_options),
            )
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier
                .size(56.dp)
                .alpha(if (dimmed) 0.4f else 1f),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.action_add_app),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AppOptions(
    app: AppEntry,
    onAction: ((AppEntry) -> Unit) -> Unit,
    onOpen: (AppEntry) -> Unit,
    onPinShortcut: (AppEntry) -> Unit,
    onAppInfo: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
) {
    val context = LocalContext.current
    val canPin = remember { CloneShortcuts.isSupported(context) }
    val icon = remember(app.icon) { app.icon.asImageBitmap() }
    Column(Modifier.padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(icon, null, Modifier.size(44.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(app.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.in_your_space),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OptionRow(Icons.AutoMirrored.Outlined.OpenInNew, R.string.action_open) { onAction(onOpen) }
        if (canPin) OptionRow(Icons.AutoMirrored.Outlined.AddToHomeScreen, R.string.action_add_shortcut) { onAction(onPinShortcut) }
        OptionRow(Icons.Outlined.Info, R.string.action_app_info) { onAction(onAppInfo) }
        OptionRow(Icons.Outlined.Delete, R.string.action_remove_from_space, destructive = true) { onAction(onRemove) }
    }
}

@Composable
private fun OptionRow(icon: ImageVector, @StringRes label: Int, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        headlineContent = { Text(stringResource(label), color = color) },
        leadingContent = { Icon(icon, null, tint = color) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
    )
}

@Composable
private fun BusyBar(@StringRes label: Int) {
    Column(Modifier.fillMaxWidth()) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PausedBanner(onResume: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.PauseCircle, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.paused_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onResume) { Text(stringResource(R.string.action_turn_on)) }
        }
    }
}

@Composable
private fun Onboarding(busy: Boolean, onCreate: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Layers, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.onboarding_body),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Feature(Icons.Outlined.ContentCopy, R.string.feature_clone_title, R.string.feature_clone_body)
        Feature(Icons.Outlined.Shield, R.string.feature_separate_title, R.string.feature_separate_body)
        Feature(Icons.Outlined.NotificationsActive, R.string.feature_notify_title, R.string.feature_notify_body)
        Feature(Icons.Outlined.Lock, R.string.feature_lock_title, R.string.feature_lock_body)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onCreate, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.action_create_space))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.onboarding_footnote),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Feature(icon: ImageVector, @StringRes title: Int, @StringRes body: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InfoMessage(icon: ImageVector, @StringRes title: Int, @StringRes body: Int) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
