package io.github.tmand54.dualspace.lock

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Base64

/**
 * The privacy lock in front of the app and its shortcuts.
 *
 * The app counts as unlocked only while you are in it: leaving it (including by opening an app in
 * the space) locks it again.
 */
class AppLock private constructor(private val prefs: SharedPreferences) {

    private val _enabled = MutableStateFlow(prefs.contains(KEY_HASH))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _biometric = MutableStateFlow(prefs.getBoolean(KEY_BIOMETRIC, false))
    val biometricEnabled: StateFlow<Boolean> = _biometric.asStateFlow()

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    val pinLength: Int get() = prefs.getInt(KEY_LENGTH, 0)

    private var failedAttempts = 0
    private var lockedOutUntil = 0L
    private var keepUnlockedOnce = false

    val isLocked: Boolean get() = _enabled.value && !_unlocked.value

    fun setPin(pin: String) {
        require(PinHasher.isValid(pin))
        val salt = PinHasher.newSalt()
        prefs.edit {
            putString(KEY_SALT, encode(salt))
            putString(KEY_HASH, encode(PinHasher.hash(pin, salt)))
            putInt(KEY_LENGTH, pin.length)
        }
        _enabled.value = true
        _unlocked.value = true
    }

    fun disable() {
        prefs.edit { clear() }
        _enabled.value = false
        _biometric.value = false
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_BIOMETRIC, enabled) }
        _biometric.value = enabled
    }

    /** Milliseconds until another PIN attempt is allowed (after too many wrong ones). */
    fun lockoutRemainingMs(): Long = (lockedOutUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0)

    /** Checks [pin]; on success the app is unlocked. */
    fun tryUnlock(pin: String): Boolean {
        if (lockoutRemainingMs() > 0) return false
        val salt = prefs.getString(KEY_SALT, null)?.let(::decode) ?: return false
        val hash = prefs.getString(KEY_HASH, null)?.let(::decode) ?: return false
        return if (PinHasher.matches(pin, salt, hash)) {
            failedAttempts = 0
            _unlocked.value = true
            true
        } else {
            if (++failedAttempts >= MAX_ATTEMPTS) {
                failedAttempts = 0
                lockedOutUntil = SystemClock.elapsedRealtime() + LOCKOUT_MS
            }
            false
        }
    }

    fun unlockedByBiometric() {
        failedAttempts = 0
        _unlocked.value = true
    }

    fun lockNow() {
        _unlocked.value = false
    }

    /** For leaving the app briefly for something it started itself (e.g. Android's setup screens). */
    fun keepUnlockedOnNextExit() {
        keepUnlockedOnce = true
    }

    fun onLeftApp() {
        if (keepUnlockedOnce) keepUnlockedOnce = false else _unlocked.value = false
    }

    companion object {
        private const val PREFS = "app_lock"
        private const val KEY_HASH = "pin_hash"
        private const val KEY_SALT = "pin_salt"
        private const val KEY_LENGTH = "pin_length"
        private const val KEY_BIOMETRIC = "biometric"
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_MS = 30_000L

        @Volatile private var instance: AppLock? = null

        fun get(context: Context): AppLock = instance ?: synchronized(this) {
            instance ?: AppLock(
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
            ).also { instance = it }
        }

        private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
        private fun decode(text: String) = Base64.getDecoder().decode(text)
    }
}

/** Fingerprint / face unlock, offered on top of the PIN. */
object Biometrics {
    private const val AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(activity: FragmentActivity, title: String, cancelLabel: String, onSuccess: () -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(cancelLabel)
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
    }
}
