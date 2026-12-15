package io.github.tmand54.dualspace.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tmand54.dualspace.R

class SettingsActions(
    val onBack: () -> Unit,
    val onEnableLock: () -> Unit,
    val onDisableLock: () -> Unit,
    val onChangePin: () -> Unit,
    val onBiometricChange: (Boolean) -> Unit,
    val onDeleteSpace: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    lockEnabled: Boolean,
    biometricEnabled: Boolean,
    biometricAvailable: Boolean,
    spaceReady: Boolean,
    snackbar: SnackbarHostState,
    actions: SettingsActions,
) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val appName = stringResource(R.string.app_name)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader(R.string.settings_privacy)
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_lock)) },
                supportingContent = { Text(stringResource(R.string.settings_lock_summary, appName)) },
                leadingContent = { Icon(Icons.Outlined.Lock, null) },
                trailingContent = {
                    Switch(
                        checked = lockEnabled,
                        onCheckedChange = { if (it) actions.onEnableLock() else actions.onDisableLock() },
                    )
                },
                modifier = Modifier.clickable { if (lockEnabled) actions.onDisableLock() else actions.onEnableLock() },
            )
            if (lockEnabled) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_change_pin)) },
                    leadingContent = { Icon(Icons.Outlined.Password, null) },
                    modifier = Modifier.clickable(onClick = actions.onChangePin),
                )
                if (biometricAvailable) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_biometric)) },
                        supportingContent = { Text(stringResource(R.string.settings_biometric_summary)) },
                        leadingContent = { Icon(Icons.Filled.Fingerprint, null) },
                        trailingContent = {
                            Switch(checked = biometricEnabled, onCheckedChange = actions.onBiometricChange)
                        },
                        modifier = Modifier.clickable { actions.onBiometricChange(!biometricEnabled) },
                    )
                }
            }

            if (spaceReady) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionHeader(R.string.settings_space)
                ListItem(
                    headlineContent = {
                        Text(stringResource(R.string.settings_delete_space), color = MaterialTheme.colorScheme.error)
                    },
                    supportingContent = { Text(stringResource(R.string.settings_delete_space_summary)) },
                    leadingContent = { Icon(Icons.Outlined.DeleteForever, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { confirmDelete = true },
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(R.string.settings_about)
            Text(
                context.getString(R.string.settings_about_body, appName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Text(
                stringResource(R.string.settings_version, versionName(context)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Outlined.DeleteForever, null) },
            title = { Text(stringResource(R.string.delete_space_title)) },
            text = { Text(stringResource(R.string.delete_space_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.onDeleteSpace()
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun SectionHeader(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

private fun versionName(context: android.content.Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
