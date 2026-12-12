package com.example.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.securityDataStore by preferencesDataStore(name = "scanforge_security")

data class SecuritySettings(
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = true,
    val hasPinSet: Boolean = false,
    val pinHash: String = ""
)

class AppLockManager(private val context: Context) {

    private val KEY_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
    private val KEY_BIO_ENABLED = booleanPreferencesKey("biometric_enabled")
    private val KEY_PIN_HASH = stringPreferencesKey("pin_hash")

    val settingsFlow: Flow<SecuritySettings> = context.securityDataStore.data.map { prefs ->
        val hash = prefs[KEY_PIN_HASH].orEmpty()
        SecuritySettings(
            appLockEnabled = prefs[KEY_LOCK_ENABLED] ?: false,
            biometricEnabled = prefs[KEY_BIO_ENABLED] ?: true,
            hasPinSet = hash.isNotBlank(),
            pinHash = hash
        )
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.securityDataStore.edit { it[KEY_LOCK_ENABLED] = enabled }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.securityDataStore.edit { it[KEY_BIO_ENABLED] = enabled }
    }

    suspend fun savePin(pin: String) {
        val digest = hashWithSalt(pin)
        context.securityDataStore.edit {
            it[KEY_PIN_HASH] = digest
            it[KEY_LOCK_ENABLED] = true
        }
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return false
        return hashWithSalt(pin) == storedHash
    }

    fun isBiometricAvailable(): Boolean {
        val manager = BiometricManager.from(context)
        val res = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        return res == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun showBiometricPrompt(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_USER_CANCELED
                ) {
                    onError(errString.toString())
                }
            }
        }
        val prompt = BiometricPrompt(activity, executor, callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock ScanForge Vault")
            .setSubtitle("Authenticate to access encrypted documents")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }

    companion object {
        fun sha256Hex(raw: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            return md.digest(raw.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        private fun hashWithSalt(pin: String): String =
            sha256Hex("scanforge_vault_pin_salt_v1:$pin")
    }
}
