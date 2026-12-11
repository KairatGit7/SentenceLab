package org.sentencelab.ai

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.sentencelab.domain.ReviewLanguage

@Serializable
internal data class ChatGptRegistration(
    val clientId: String,
    val subject: String,
    val email: String,
    val accessToken: String = "",
    val refreshToken: String = "",
    val idToken: String = "",
    val expiresAt: Long = 0,
    val scopes: Set<String> = emptySet(),
    val model: String = "",
) {
    override fun toString() = "ChatGptRegistration([redacted])"
    fun signedOut() = copy(accessToken = "", refreshToken = "", idToken = "", expiresAt = 0, scopes = emptySet())
}

@Serializable
internal data class ChatGptSaved(
    val hostId: String,
    val accounts: List<ChatGptRegistration> = emptyList(),
    val active: String? = null,
    val language: ReviewLanguage = ReviewLanguage.ENGLISH,
    val welcomed: Boolean = false,
) {
    override fun toString() = "ChatGptSaved([redacted])"
}

/** Separate from custom API keys; credentials and identity are never exported with learning data. */
@Singleton
class ChatGptStore @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("chatgpt_connection", Context.MODE_PRIVATE)
    private val alias = "sentencelab.chatgpt.v1.${context.packageName}"

    @Synchronized
    internal fun load(): ChatGptSaved {
        try {
            val saved = preferences.getString("encrypted", null)
                ?: return ChatGptSaved("urn:uuid:${UUID.randomUUID()}").also(::save)
            val parts = saved.split(':')
            check(parts.size == 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            return Json.decodeFromString<ChatGptSaved>(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)).toString(Charsets.UTF_8))
        } catch (_: Exception) { throw AiException(AiFailure.STORAGE) }
    }

    @Synchronized
    @SuppressLint("UseKtx") // commit must succeed before rotating credentials are used.
    internal fun save(value: ChatGptSaved) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secret())
            val raw = Json.encodeToString(value).toByteArray(Charsets.UTF_8)
            val encrypted = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(cipher.doFinal(raw), Base64.NO_WRAP)
            check(preferences.edit().putString("encrypted", encrypted).commit())
        } catch (_: Exception) { throw AiException(AiFailure.STORAGE) }
    }

    @Synchronized
    @SuppressLint("UseKtx")
    internal fun clear() {
        try {
            check(preferences.edit().clear().commit())
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
        } catch (_: Exception) { throw AiException(AiFailure.STORAGE) }
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
}
