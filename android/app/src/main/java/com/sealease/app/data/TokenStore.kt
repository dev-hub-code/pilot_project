package com.sealease.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class Tokens(val accessToken: String, val refreshToken: String)

/** Where the signed-in session's tokens live between launches. */
interface TokenStore {
    suspend fun load(): Tokens?
    suspend fun save(tokens: Tokens)
    suspend fun clear()
}

private val Context.tokenData by preferencesDataStore(name = "session")

/**
 * Keeps the tokens encrypted with an AES key held by the Android Keystore: the key never leaves the device's secure
 * hardware (where it has some), so a copy of the app's files is useless without the phone. Backups are off in the
 * manifest for the same reason.
 */
class KeystoreTokenStore(private val context: Context) : TokenStore {

    private val entry = stringPreferencesKey("tokens")

    override suspend fun load(): Tokens? {
        val sealed = context.tokenData.data.first()[entry] ?: return null
        return runCatching { ApiJson.decodeFromString<Tokens>(open(sealed)) }
            // A key lost with a factory reset or OS upgrade leaves data nobody can read: start signed out.
            .onFailure { clear() }
            .getOrNull()
    }

    override suspend fun save(tokens: Tokens) {
        val sealed = seal(ApiJson.encodeToString(Tokens.serializer(), tokens))
        context.tokenData.edit { it[entry] = sealed }
    }

    override suspend fun clear() {
        context.tokenData.edit { it.remove(entry) }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** "iv.ciphertext", both Base64. */
    private fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return b64(cipher.iv) + "." + b64(encrypted)
    }

    private fun open(sealed: String): String {
        val (iv, encrypted) = sealed.split('.', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "sealease_session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** In memory only: for tests. */
class MemoryTokenStore(private var tokens: Tokens? = null) : TokenStore {
    override suspend fun load() = tokens
    override suspend fun save(tokens: Tokens) { this.tokens = tokens }
    override suspend fun clear() { tokens = null }
}
