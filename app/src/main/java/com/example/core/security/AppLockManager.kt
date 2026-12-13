package com.example.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.fragment.app.FragmentActivity
import com.example.core.i18n.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.hisabPrefsStore by preferencesDataStore(name = "hisabsathi_prefs")

enum class AppRoleMode {
    ALL,
    MERCHANT,
    CUSTOMER;

    companion object {
        fun safeParse(raw: String?): AppRoleMode =
            entries.firstOrNull { it.name == raw } ?: ALL
    }
}

data class UserPreferences(
    val language: AppLanguage = AppLanguage.BN,
    val activeBusinessId: String = "",
    val pinHash: String? = null,
    val biometricEnabled: Boolean = false,
    val preferredRoleMode: AppRoleMode = AppRoleMode.ALL,
    val personalPhone: String? = null,
    val archivedSharedTxIds: Set<String> = emptySet(),
    val lastTrustedEpochMs: Long = 0L
) {
    val isPinLockEnabled: Boolean get() = !pinHash.isNullOrBlank()
}

class AppLockManager(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language_code")
        val ACTIVE_BUSINESS = stringPreferencesKey("active_business_id")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val ROLE_MODE = stringPreferencesKey("preferred_role_mode")
        val PERSONAL_PHONE = stringPreferencesKey("personal_phone")
        val ARCHIVED_SHARED_IDS = stringSetPreferencesKey("archived_shared_tx_ids")
        val LAST_TRUSTED_EPOCH_MS = longPreferencesKey("last_trusted_epoch_ms")
    }

    val preferencesFlow: Flow<UserPreferences> = context.hisabPrefsStore.data.map { prefs ->
        UserPreferences(
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            activeBusinessId = prefs[Keys.ACTIVE_BUSINESS] ?: "",
            pinHash = prefs[Keys.PIN_HASH],
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            preferredRoleMode = AppRoleMode.safeParse(prefs[Keys.ROLE_MODE]),
            personalPhone = prefs[Keys.PERSONAL_PHONE],
            archivedSharedTxIds = prefs[Keys.ARCHIVED_SHARED_IDS] ?: emptySet(),
            lastTrustedEpochMs = prefs[Keys.LAST_TRUSTED_EPOCH_MS] ?: 0L
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.hisabPrefsStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setActiveBusinessId(businessId: String) {
        context.hisabPrefsStore.edit { it[Keys.ACTIVE_BUSINESS] = businessId }
    }

    suspend fun setPreferredRoleMode(mode: AppRoleMode) {
        context.hisabPrefsStore.edit { it[Keys.ROLE_MODE] = mode.name }
    }

    suspend fun setPersonalPhone(phone: String?) {
        val clean = phone?.trim()?.takeIf { it.isNotBlank() }?.take(40)
        context.hisabPrefsStore.edit { prefs ->
            if (clean == null) prefs.remove(Keys.PERSONAL_PHONE)
            else prefs[Keys.PERSONAL_PHONE] = clean
        }
    }

    suspend fun archiveSharedTx(txUuid: String) {
        context.hisabPrefsStore.edit { prefs ->
            val current = prefs[Keys.ARCHIVED_SHARED_IDS] ?: emptySet()
            prefs[Keys.ARCHIVED_SHARED_IDS] = current + txUuid
        }
    }

    suspend fun unarchiveSharedTx(txUuid: String) {
        context.hisabPrefsStore.edit { prefs ->
            val current = prefs[Keys.ARCHIVED_SHARED_IDS] ?: emptySet()
            prefs[Keys.ARCHIVED_SHARED_IDS] = current - txUuid
        }
    }

    suspend fun updateLastTrustedEpochMs(epochMs: Long) {
        if (epochMs <= 0L) return
        context.hisabPrefsStore.edit { prefs ->
            val current = prefs[Keys.LAST_TRUSTED_EPOCH_MS] ?: 0L
            if (epochMs > current) {
                prefs[Keys.LAST_TRUSTED_EPOCH_MS] = epochMs
            }
        }
    }

    suspend fun setPin(pin: String) {
        val hash = sha256("HS_PIN_SALT_$pin")
        context.hisabPrefsStore.edit { it[Keys.PIN_HASH] = hash }
    }

    suspend fun clearPin() {
        context.hisabPrefsStore.edit {
            it.remove(Keys.PIN_HASH)
            it[Keys.BIOMETRIC_ENABLED] = false
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.hisabPrefsStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    fun verifyPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank()) return true
        return sha256("HS_PIN_SALT_$pin") == storedHash
    }

    fun canUseBiometric(): Boolean {
        val manager = BiometricManager.from(context)
        val result = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun showBiometricPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED
                    ) {
                        onError(errString.toString())
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .build()
        prompt.authenticate(info)
    }

    private fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
