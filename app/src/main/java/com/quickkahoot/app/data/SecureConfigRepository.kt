package com.quickkahoot.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class AiProvider(val displayName: String, val defaultModel: String, val defaultBaseUrl: String) {
    GEMINI(
        displayName = "Gemini API",
        defaultModel = "gemini-2.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com"
    ),
    OPENAI_COMPATIBLE(
        displayName = "OpenAI-Compatible",
        defaultModel = "llama-3.1-8b-instant",
        defaultBaseUrl = "https://api.groq.com/openai/v1"
    )
}

data class ApiConfig(
    val provider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val model: String = AiProvider.GEMINI.defaultModel,
    val baseUrl: String = AiProvider.GEMINI.defaultBaseUrl
)

class SecureConfigRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<ApiConfig> = _config.asStateFlow()

    fun saveConfig(newConfig: ApiConfig) {
        val sanitizedModel = newConfig.model.trim().ifEmpty { newConfig.provider.defaultModel }
        val sanitizedUrl = newConfig.baseUrl.trim().trimEnd('/').ifEmpty { newConfig.provider.defaultBaseUrl }
        val sanitizedKey = newConfig.apiKey.trim()

        val encryptedKey = if (sanitizedKey.isNotEmpty()) encrypt(sanitizedKey) else ""

        prefs.edit()
            .putString(KEY_PROVIDER, newConfig.provider.name)
            .putString(KEY_API_KEY_ENC, encryptedKey)
            .putString(KEY_MODEL, sanitizedModel)
            .putString(KEY_BASE_URL, sanitizedUrl)
            .apply()

        _config.value = ApiConfig(
            provider = newConfig.provider,
            apiKey = sanitizedKey,
            model = sanitizedModel,
            baseUrl = sanitizedUrl
        )
    }

    private fun loadConfig(): ApiConfig {
        val providerName = prefs.getString(KEY_PROVIDER, AiProvider.GEMINI.name)
        val provider = runCatching { AiProvider.valueOf(providerName ?: AiProvider.GEMINI.name) }
            .getOrDefault(AiProvider.GEMINI)

        val encryptedKey = prefs.getString(KEY_API_KEY_ENC, "") ?: ""
        val decryptedKey = if (encryptedKey.isNotEmpty()) decrypt(encryptedKey) else ""

        val model = prefs.getString(KEY_MODEL, provider.defaultModel)?.ifBlank { provider.defaultModel }
            ?: provider.defaultModel
        val baseUrl = prefs.getString(KEY_BASE_URL, provider.defaultBaseUrl)?.ifBlank { provider.defaultBaseUrl }
            ?: provider.defaultBaseUrl

        return ApiConfig(
            provider = provider,
            apiKey = decryptedKey,
            model = model,
            baseUrl = baseUrl
        )
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            return existing.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivSize = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val cipherBytes = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrDefault("")
    }

    companion object {
        private const val PREFS_NAME = "quickkahoot_secure_prefs"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_API_KEY_ENC = "api_key_enc"
        private const val KEY_MODEL = "model"
        private const val KEY_BASE_URL = "base_url"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "quickkahoot_api_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
