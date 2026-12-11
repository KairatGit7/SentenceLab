package org.sentencelab.ai

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.*
import org.sentencelab.domain.ReviewLanguage

/** All configuration, including the token, is encrypted with a non-exportable Android Keystore key. */
@Singleton
class AiSettingsStore @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("ai_connection", Context.MODE_PRIVATE)
    private val alias = "sentencelab.ai.connection.v1.${context.packageName}"

    @Synchronized
    fun load(): Pair<AiConfiguration, String> {
        try {
            val saved = preferences.getString("encrypted", null) ?: return AiConfiguration() to ""
            val pieces = saved.split(':')
            check(pieces.size == 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, Base64.decode(pieces[0], Base64.NO_WRAP)))
            val raw = cipher.doFinal(Base64.decode(pieces[1], Base64.NO_WRAP)).toString(Charsets.UTF_8)
            val values = Json.parseToJsonElement(raw).jsonObject
            val token = values.getValue("key").jsonPrimitive.content
            val configuration = AiConfiguration(
                baseUrl = values.getValue("baseUrl").jsonPrimitive.content,
                model = values.getValue("model").jsonPrimitive.content,
                language = ReviewLanguage.valueOf(values.getValue("language").jsonPrimitive.content),
                hasKey = token.isNotEmpty(), saved = true,
            )
            AiProtocol.validate(configuration, token)
            return configuration to token
        } catch (_: Exception) {
            throw AiException(AiFailure.STORAGE)
        }
    }

    @Synchronized
    @SuppressLint("UseKtx") // Need commit's boolean result; the KTX edit wrapper discards it.
    fun save(configuration: AiConfiguration, replacementKey: String?, removeKey: Boolean): AiConfiguration {
        try {
            val next = configuration.copy(baseUrl = configuration.baseUrl.trim().trimEnd('/'), model = configuration.model.trim())
            // Never silently reuse a provider's token when the destination URL changes.
            val key = if (removeKey) "" else replacementKey?.trim() ?: load().let { (old, token) ->
                if (token.isNotEmpty() && old.baseUrl != next.baseUrl) throw AiException(AiFailure.KEY_DESTINATION)
                token
            }
            AiProtocol.validate(next, key)
            val raw = buildJsonObject {
                put("baseUrl", next.baseUrl); put("model", next.model)
                put("language", next.language.name); put("key", key)
            }.toString()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secret())
            val encoded = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(cipher.doFinal(raw.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            check(preferences.edit().putString("encrypted", encoded).commit())
            return next.copy(hasKey = key.isNotEmpty(), saved = true)
        } catch (error: AiException) {
            throw error
        } catch (_: Exception) {
            throw AiException(AiFailure.STORAGE)
        }
    }

    @Synchronized
    @SuppressLint("UseKtx") // Surface write failures instead of silently deleting only the UI state.
    fun clear() {
        try {
            check(preferences.edit().clear().commit())
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
        } catch (_: Exception) {
            throw AiException(AiFailure.STORAGE)
        }
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }
}
