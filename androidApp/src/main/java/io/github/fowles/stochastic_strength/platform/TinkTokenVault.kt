package io.github.fowles.stochastic_strength.platform

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import io.github.fowles.stochastic_strength.domain.strava.StoredTokens
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import java.security.GeneralSecurityException

/**
 * Tink holds an AES256-GCM keyset in private SharedPreferences, itself wrapped by a master key in the
 * AndroidKeyStore; each token is AEAD-encrypted and stored as base64 in plain SharedPreferences.
 * The file and key names are the ones every installed copy already has on disk — never rename them.
 */
class TinkTokenVault(context: Context) : TokenVault {
    private val prefs = context.getSharedPreferences("strava_tokens", Context.MODE_PRIVATE)

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREF_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override fun save(accessToken: String, refreshToken: String, expiresAt: Long) = prefs.edit {
        putString(KEY_ACCESS, encrypt(accessToken))
        putString(KEY_REFRESH, encrypt(refreshToken))
        putLong(KEY_EXPIRES_AT, expiresAt) // not secret; stored plain
    }

    override fun load() = StoredTokens(
        accessToken = prefs.getString(KEY_ACCESS, null)?.let(::decryptOrNull),
        refreshToken = prefs.getString(KEY_REFRESH, null)?.let(::decryptOrNull),
        expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L),
    )

    override fun clear() = prefs.edit { clear() }

    private fun encrypt(plaintext: String): String =
        Base64.encodeToString(aead.encrypt(plaintext.toByteArray(Charsets.UTF_8), ASSOCIATED_DATA), Base64.NO_WRAP)

    // Tink verifies the GCM tag on decrypt; any failure (tamper, or a missing keyset after a device
    // restore) throws. Tokens are revocable, so treat that as logged-out rather than crashing.
    private fun decryptOrNull(stored: String): String? = try {
        String(aead.decrypt(Base64.decode(stored, Base64.NO_WRAP), ASSOCIATED_DATA), Charsets.UTF_8)
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: IllegalArgumentException) {
        null // malformed base64
    }

    private companion object {
        const val KEYSET_NAME = "strava_tink_keyset"
        const val KEYSET_PREF_FILE = "strava_tink_prefs"
        const val MASTER_KEY_URI = "android-keystore://strava_token_master_key"
        val ASSOCIATED_DATA = ByteArray(0)
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
    }
}
