package io.github.tmand54.dualspace.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import io.github.tmand54.dualspace.R
import io.github.tmand54.dualspace.lock.AppLock
import io.github.tmand54.dualspace.lock.Biometrics
import io.github.tmand54.dualspace.lock.PinHasher

/** Full-screen lock shown before the app (or one of its shortcuts) opens. */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val lock = remember { AppLock.get(context) }
    val biometricEnabled by lock.biometricEnabled.collectAsState()
    val canUseBiometric = biometricEnabled && remember { Biometrics.isAvailable(context) }
    val activity = remember { context.findFragmentActivity() }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val biometricTitle = stringResource(R.string.lock_biometric_title)
    val usePin = stringResource(R.string.lock_use_pin)
    val promptBiometric = {
        activity?.let {
            Biometrics.authenticate(it, biometricTitle, usePin) {
                lock.unlockedByBiometric()
                onUnlocked()
            }
        }
    }
    LaunchedEffect(Unit) { if (canUseBiometric) promptBiometric() }

    val tooMany = stringResource(R.string.lock_too_many_attempts)
    val wrong = stringResource(R.string.lock_wrong_pin)
    fun submit(candidate: String) {
        pin = ""
        when {
            lock.lockoutRemainingMs() > 0 -> error = tooMany
            lock.tryUnlock(candidate) -> onUnlocked()
            lock.lockoutRemainingMs() > 0 -> error = tooMany
            else -> error = wrong
        }
    }

    PinPad(
        icon = Icons.Outlined.Lock,
        title = stringResource(R.string.lock_title),
        message = error ?: stringResource(R.string.lock_subtitle),
        isError = error != null,
        entered = pin.length,
        dots = lock.pinLength.coerceAtLeast(pin.length),
        onDigit = { digit ->
            if (pin.length < PinHasher.MAX_LENGTH) {
                pin += digit
                error = null
                if (pin.length == lock.pinLength) submit(pin)
            }
        },
        onBackspace = { pin = pin.dropLast(1) },
        leftKey = if (canUseBiometric) {
            {
                IconButton(onClick = { promptBiometric() }, modifier = Modifier.size(72.dp)) {
                    Icon(Icons.Filled.Fingerprint, stringResource(R.string.lock_use_biometric), Modifier.size(32.dp))
                }
            }
        } else {
            null
        },
    )
}

/** Two-step "choose a PIN, then confirm it" flow. */
@Composable
fun SetPinScreen(onDone: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var first by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val mismatch = stringResource(R.string.set_pin_mismatch)

    BackHandler(onBack = onCancel)

    val confirming = first != null
    PinPad(
        icon = Icons.Outlined.Lock,
        title = stringResource(if (confirming) R.string.set_pin_confirm_title else R.string.set_pin_title),
        message = error ?: stringResource(R.string.set_pin_hint, PinHasher.MIN_LENGTH, PinHasher.MAX_LENGTH),
        isError = error != null,
        entered = pin.length,
        dots = maxOf(pin.length, first?.length ?: PinHasher.MIN_LENGTH),
        onDigit = {
            if (pin.length < PinHasher.MAX_LENGTH) {
                pin += it
                error = null
            }
        },
        onBackspace = { pin = pin.dropLast(1) },
        confirmLabel = stringResource(if (confirming) R.string.set_pin_done else R.string.set_pin_next),
        confirmEnabled = PinHasher.isValid(pin),
        onConfirm = {
            val chosen = first
            when {
                chosen == null -> {
                    first = pin
                    pin = ""
                }
                chosen == pin -> {
                    AppLock.get(context).setPin(pin)
                    onDone()
                }
                else -> {
                    first = null
                    pin = ""
                    error = mismatch
                }
            }
        },
        onCancel = onCancel,
    )
}

@Composable
private fun PinPad(
    icon: ImageVector,
    title: String,
    message: String,
    isError: Boolean,
    entered: Int,
    dots: Int,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    leftKey: (@Composable () -> Unit)? = null,
    confirmLabel: String? = null,
    confirmEnabled: Boolean = false,
    onConfirm: () -> Unit = {},
    onCancel: (() -> Unit)? = null,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .safeDrawingPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(dots) { index ->
                    val filled = index < entered
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isError -> MaterialTheme.colorScheme.error
                                    filled -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                    )
                }
            }
            Spacer(Modifier.weight(1f))

            val rows = listOf("123", "456", "789")
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { digit -> DigitKey(digit, onDigit) }
                }
                Spacer(Modifier.height(16.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) { leftKey?.invoke() }
                DigitKey('0', onDigit)
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    IconButton(onClick = onBackspace, enabled = entered > 0, modifier = Modifier.size(72.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Backspace, stringResource(R.string.pin_delete))
                    }
                }
            }

            if (confirmLabel != null) {
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (onCancel != null) TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmLabel) }
                }
            } else {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DigitKey(digit: Char, onDigit: (Char) -> Unit) {
    FilledTonalIconButton(onClick = { onDigit(digit) }, modifier = Modifier.size(72.dp)) {
        Text(digit.toString(), fontSize = 26.sp, style = MaterialTheme.typography.headlineSmall)
    }
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
