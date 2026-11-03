package com.example.memoapp.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

private const val KEY_ALIAS = "memo_ai_settings_v1"

class AiSettingsStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, "ai_settings.json"))

    fun load(): AiSettings = runCatching {
        val data = JSONObject(String(file.readFully(), Charsets.UTF_8))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(),
            GCMParameterSpec(128, Base64.decode(data.getString("iv"), Base64.NO_WRAP)),
        )
        AiSettings(
            baseUrl = data.getString("baseUrl"),
            model = data.getString("model"),
            apiKey = String(cipher.doFinal(Base64.decode(data.getString("secret"), Base64.NO_WRAP)), Charsets.UTF_8),
        )
    }.getOrDefault(AiSettings())

    fun save(settings: AiSettings) {
        settings.validate()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = JSONObject()
            .put("baseUrl", settings.baseUrl.trim())
            .put("model", settings.model.trim())
            .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("secret", Base64.encodeToString(cipher.doFinal(settings.apiKey.trim().toByteArray(Charsets.UTF_8)), Base64.NO_WRAP))
        val output = file.startWrite()
        try {
            output.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (exception: Exception) {
            file.failWrite(output)
            throw exception
        }
    }

    fun clear() {
        file.delete()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS)
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
    }
}
