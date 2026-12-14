package com.example.memoapp

import android.content.SharedPreferences
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.AiSettingsSaveResult
import com.example.memoapp.ai.SecretKeyState
import com.example.memoapp.data.AesGcmSecretCipher
import com.example.memoapp.data.AndroidMemoPreferences
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.KeystoreKeyRecoveryManager
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.SecretEnvelopeCodec
import com.example.memoapp.data.SecretStringCipher
import com.example.memoapp.data.ThemeMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class MemoPreferencesTest {

    private class InMemorySharedPreferences : SharedPreferences {
        val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearRequested) {
                    data.clear()
                }
                pending.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    private fun generateTestAesKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun secretEnvelopeCodecEncodesDecodesAndRejectsMalformedPayloads() {
        val iv = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        val cipher = byteArrayOf(21, 22, 23, 24, 25)
        val encoded = SecretEnvelopeCodec.encodeEnvelope(iv, cipher)

        assertTrue(SecretEnvelopeCodec.isEncrypted(encoded))
        val decoded = SecretEnvelopeCodec.decodeEnvelope(encoded)
        assertNotNull(decoded)
        assertArrayEquals(iv, decoded!!.first)
        assertArrayEquals(cipher, decoded.second)

        assertFalse(SecretEnvelopeCodec.isEncrypted("plain-api-key"))
        assertNull(SecretEnvelopeCodec.decodeEnvelope("plain-api-key"))
        assertNull(SecretEnvelopeCodec.decodeEnvelope("enc:v1:"))
        assertNull(SecretEnvelopeCodec.decodeEnvelope("enc:v1:onlyonepart"))
        assertNull(SecretEnvelopeCodec.decodeEnvelope("enc:v1::Y2lwaGVy"))
        assertNull(SecretEnvelopeCodec.decodeEnvelope("enc:v1:aXY=:"))
        assertNull(SecretEnvelopeCodec.decodeEnvelope("enc:v1:aXY=:Y2lwaGVy:extra"))
        assertNull(SecretEnvelopeCodec.decodeEnvelope("enc:v1:!!!:@@@"))
    }

    @Test
    fun aesGcmCipherEncryptsWithDistinctIvsDecryptsAndDetectsTampering() {
        val key = generateTestAesKey()
        val cipher = AesGcmSecretCipher { key }

        val first = cipher.encrypt("sk-test-token-12345")
        val second = cipher.encrypt("sk-test-token-12345")
        assertNotNull(first)
        assertNotNull(second)
        assertTrue(SecretEnvelopeCodec.isEncrypted(first!!))
        assertNotEquals("每次加密应使用随机 IV", first, second)
        assertEquals("sk-test-token-12345", cipher.decrypt(first))
        assertEquals("sk-test-token-12345", cipher.decrypt(second!!))

        // 验证 GCM 认证标签可检测密文篡改
        val (iv, rawCipher) = SecretEnvelopeCodec.decodeEnvelope(first)!!
        rawCipher[0] = (rawCipher[0].toInt() xor 0xFF).toByte()
        val tampered = SecretEnvelopeCodec.encodeEnvelope(iv, rawCipher)
        assertNull(cipher.decrypt(tampered))

        // 空字符串直接透传
        assertEquals("", cipher.encrypt(""))
        assertEquals("", cipher.decrypt(""))
    }

    @Test
    fun aesGcmCipherPassesThroughLegacyPlaintextAndHandlesUnavailableKey() {
        val cipherWithoutKey = AesGcmSecretCipher { null }
        assertNull(cipherWithoutKey.encrypt("sk-secret"))
        assertEquals("legacy-plain-key", cipherWithoutKey.decrypt("legacy-plain-key"))

        val workingCipher = AesGcmSecretCipher { generateTestAesKey() }
        val encrypted = workingCipher.encrypt("sk-secret")!!
        assertNull(cipherWithoutKey.decrypt(encrypted))
    }

    @Test
    fun androidMemoPreferencesEncryptsApiKeysAndTransparentlyUpgradesLegacyPlaintext() {
        val prefs = InMemorySharedPreferences()
        val key = generateTestAesKey()
        val preferences = AndroidMemoPreferences(prefs, AesGcmSecretCipher { key })

        // 1. 写入配置后，SharedPreferences 中仅存密文信封而不存明文
        preferences.setAiSettings(
            AiSettings(
                deepSeekApiKey = "  sk-deepseek-alpha  ",
                sttApiKey = "sk-stt-beta",
                visionApiKey = "sk-vision-gamma",
            ),
        )
        val rawDeepSeek = prefs.getString("ai_deepseek_api_key", null)!!
        val rawStt = prefs.getString("ai_stt_api_key", null)!!
        val rawVision = prefs.getString("ai_vision_api_key", null)!!
        assertTrue(SecretEnvelopeCodec.isEncrypted(rawDeepSeek))
        assertTrue(SecretEnvelopeCodec.isEncrypted(rawStt))
        assertTrue(SecretEnvelopeCodec.isEncrypted(rawVision))
        assertFalse(rawDeepSeek.contains("sk-deepseek-alpha"))
        assertFalse(rawStt.contains("sk-stt-beta"))
        assertFalse(rawVision.contains("sk-vision-gamma"))

        val loaded = preferences.getAiSettings()
        assertEquals("sk-deepseek-alpha", loaded.deepSeekApiKey)
        assertEquals("sk-stt-beta", loaded.sttApiKey)
        assertEquals("sk-vision-gamma", loaded.visionApiKey)

        // 2. 模拟旧版本遗留明文存储，首次读取时返回明文并透明原地升级为密文
        prefs.data["ai_deepseek_api_key"] = "legacy-deepseek-plain"
        prefs.data["ai_stt_api_key"] = "legacy-stt-plain"
        prefs.data["ai_vision_api_key"] = "legacy-vision-plain"

        val upgradedRead = preferences.getAiSettings()
        assertEquals("legacy-deepseek-plain", upgradedRead.deepSeekApiKey)
        assertEquals("legacy-stt-plain", upgradedRead.sttApiKey)
        assertEquals("legacy-vision-plain", upgradedRead.visionApiKey)
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_deepseek_api_key", "")!!))
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_stt_api_key", "")!!))
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_vision_api_key", "")!!))
        assertEquals("legacy-deepseek-plain", preferences.getAiSettings().deepSeekApiKey)
    }

    @Test
    fun androidMemoPreferencesNeverFallsBackToPlaintextAndMarksCorruptCiphertextUnreadable() {
        val prefs = InMemorySharedPreferences()
        val unavailableCipher = AesGcmSecretCipher { null }
        val fallbackPrefs = AndroidMemoPreferences(prefs, unavailableCipher)

        // 1. Keystore 不可用时，三类密钥写入均禁止明文回退，并返回用户提示
        val failedSave = fallbackPrefs.saveAiSettings(
            AiSettings(
                deepSeekApiKey = "fake-ds-no-plaintext-01",
                sttApiKey = "fake-stt-no-plaintext-02",
                visionApiKey = "fake-vision-no-plaintext-03",
                deepSeekModel = "deepseek-reasoner",
            ),
        )
        assertFalse(failedSave.isSuccess)
        assertEquals(listOf("DeepSeek", "语音转写", "图片识图"), failedSave.encryptionFailedKeys)
        assertNotNull(failedSave.warningMessage)
        assertEquals("", prefs.getString("ai_deepseek_api_key", ""))
        assertEquals("", prefs.getString("ai_stt_api_key", ""))
        assertEquals("", prefs.getString("ai_vision_api_key", ""))
        assertEquals("deepseek-reasoner", failedSave.savedSettings.deepSeekModel)

        // 2. 已加密的数据在密钥失效/损坏时，明确标记为 UNREADABLE（绝不当作 EMPTY），且保留原密文
        val workingCipher = AesGcmSecretCipher { generateTestAesKey() }
        val encryptedDs = workingCipher.encrypt("fake-real-ds")!!
        val encryptedVision = workingCipher.encrypt("fake-real-vision")!!
        prefs.data["ai_deepseek_api_key"] = encryptedDs
        prefs.data["ai_deepseek_cleared"] = false
        prefs.data["ai_stt_api_key"] = "enc:v1:corrupted:payload"
        prefs.data["ai_vision_api_key"] = encryptedVision
        prefs.data["ai_vision_cleared"] = false

        val brokenRead = fallbackPrefs.getAiSettings()
        assertEquals("", brokenRead.deepSeekApiKey)
        assertEquals("", brokenRead.sttApiKey)
        assertEquals("", brokenRead.visionApiKey)
        assertEquals(SecretKeyState.UNREADABLE, brokenRead.deepSeekKeyState)
        assertEquals(SecretKeyState.UNREADABLE, brokenRead.sttKeyState)
        assertEquals(SecretKeyState.UNREADABLE, brokenRead.visionKeyState)
        assertTrue(brokenRead.hasUnreadableSecretKeys)
        assertEquals(listOf("DeepSeek", "语音转写", "图片识图"), brokenRead.unreadableKeyLabels)
        assertEquals(encryptedDs, prefs.getString("ai_deepseek_api_key", null))
        assertEquals("enc:v1:corrupted:payload", prefs.getString("ai_stt_api_key", null))
        assertEquals(encryptedVision, prefs.getString("ai_vision_api_key", null))
    }

    @Test
    fun androidMemoPreferencesClearsKeysProperlyWithoutEncryptingEmptyString() {
        val prefs = InMemorySharedPreferences()
        val cipher = object : SecretStringCipher {
            override fun encrypt(plaintext: String): String = "enc:v1:aXY=:Y2lwaGVy"
            override fun decrypt(stored: String): String = "decoded"
        }
        val preferences = AndroidMemoPreferences(prefs, cipher)

        preferences.setAiSettings(AiSettings(deepSeekApiKey = "", sttApiKey = "", visionApiKey = ""))
        assertEquals("", prefs.getString("ai_deepseek_api_key", null))
        assertEquals("", prefs.getString("ai_stt_api_key", null))
        assertEquals("", prefs.getString("ai_vision_api_key", null))
        assertTrue(prefs.getBoolean("ai_deepseek_cleared", false))
        assertTrue(prefs.getBoolean("ai_vision_cleared", false))
    }

    @Test
    fun transientKeystoreFailureNeverDeletesOrRegeneratesAliasAndRecoversOldCiphertext() {
        val storedKey = AtomicReference<SecretKey?>(null)
        val transientFault = AtomicBoolean(false)
        val faultType = AtomicReference<Exception>(KeyStoreException("simulated transient TEE busy"))
        val generateCalls = AtomicInteger(0)

        val keyManager = KeystoreKeyRecoveryManager(
            hasAlias = { storedKey.get() != null },
            loadKey = {
                if (transientFault.get()) throw faultType.get()
                storedKey.get()
            },
            generateKey = {
                generateCalls.incrementAndGet()
                generateTestAesKey().also { storedKey.set(it) }
            },
        )

        val prefs = InMemorySharedPreferences()
        val preferences = AndroidMemoPreferences(prefs, AesGcmSecretCipher { keyManager.getOrCreateSecretKey() })

        // 1. 首次写入生成一次密钥并加密三类假密钥
        val initialSave = preferences.saveAiSettings(
            AiSettings(
                deepSeekApiKey = "fake-ds-transient-001",
                sttApiKey = "fake-stt-transient-002",
                visionApiKey = "fake-vision-transient-003",
            ),
        )
        assertTrue(initialSave.isSuccess)
        assertEquals(1, generateCalls.get())
        val origDsCipher = prefs.getString("ai_deepseek_api_key", "").orEmpty()
        val origSttCipher = prefs.getString("ai_stt_api_key", "").orEmpty()
        val origVisionCipher = prefs.getString("ai_vision_api_key", "").orEmpty()
        assertTrue(SecretEnvelopeCodec.isEncrypted(origDsCipher))
        assertTrue(SecretEnvelopeCodec.isEncrypted(origSttCipher))
        assertTrue(SecretEnvelopeCodec.isEncrypted(origVisionCipher))

        // 2. 模拟短暂 KeyStoreException 与 UnrecoverableKeyException：严禁自动删除别名或重新生成密钥
        transientFault.set(true)
        val readDuringKsFault = preferences.getAiSettings()
        assertEquals(SecretKeyState.UNREADABLE, readDuringKsFault.deepSeekKeyState)
        assertEquals(SecretKeyState.UNREADABLE, readDuringKsFault.sttKeyState)
        assertEquals(SecretKeyState.UNREADABLE, readDuringKsFault.visionKeyState)
        assertEquals(1, generateCalls.get())

        faultType.set(UnrecoverableKeyException("simulated lockscreen unavailable"))
        val readDuringUnrecoverable = preferences.getAiSettings()
        assertEquals(SecretKeyState.UNREADABLE, readDuringUnrecoverable.deepSeekKeyState)
        assertEquals(1, generateCalls.get())
        assertEquals(origDsCipher, prefs.getString("ai_deepseek_api_key", null))
        assertEquals(origSttCipher, prefs.getString("ai_stt_api_key", null))
        assertEquals(origVisionCipher, prefs.getString("ai_vision_api_key", null))

        // 3. 瞬时故障恢复后，重试读取应使用原密钥无损解密三类旧密文
        transientFault.set(false)
        val recovered = preferences.getAiSettings()
        assertEquals(1, generateCalls.get())
        assertFalse(recovered.hasUnreadableSecretKeys)
        assertEquals(SecretKeyState.AVAILABLE, recovered.deepSeekKeyState)
        assertEquals(SecretKeyState.AVAILABLE, recovered.sttKeyState)
        assertEquals(SecretKeyState.AVAILABLE, recovered.visionKeyState)
        assertEquals("fake-ds-transient-001", recovered.deepSeekApiKey)
        assertEquals("fake-stt-transient-002", recovered.sttApiKey)
        assertEquals("fake-vision-transient-003", recovered.visionApiKey)
    }

    @Test
    fun encryptionFailurePreservesExistingCiphertextAndNeverWritesPlaintextForAllThreeKeys() {
        val key = generateTestAesKey()
        val encryptBlocked = AtomicBoolean(false)
        val realCipher = AesGcmSecretCipher { key }
        val switchableCipher = object : SecretStringCipher {
            override fun encrypt(plaintext: String): String? =
                if (encryptBlocked.get()) null else realCipher.encrypt(plaintext)

            override fun decrypt(stored: String): String? = realCipher.decrypt(stored)
        }
        val prefs = InMemorySharedPreferences()
        val preferences = AndroidMemoPreferences(prefs, switchableCipher)

        assertTrue(
            preferences.saveAiSettings(
                AiSettings(
                    deepSeekApiKey = "fake-orig-ds",
                    sttApiKey = "fake-orig-stt",
                    visionApiKey = "fake-orig-vision",
                ),
            ).isSuccess,
        )
        val oldDs = prefs.getString("ai_deepseek_api_key", "").orEmpty()
        val oldStt = prefs.getString("ai_stt_api_key", "").orEmpty()
        val oldVision = prefs.getString("ai_vision_api_key", "").orEmpty()

        // 加密失败时尝试更新全部三类密钥：严禁写明文、必须保留旧密文并提示三项均失败
        encryptBlocked.set(true)
        val updateResult = preferences.saveAiSettings(
            AiSettings(
                deepSeekApiKey = "fake-new-ds-secret",
                sttApiKey = "fake-new-stt-secret",
                visionApiKey = "fake-new-vision-secret",
                ttsAutoSpeak = true,
            ),
        )
        assertFalse(updateResult.isSuccess)
        assertEquals(listOf("DeepSeek", "语音转写", "图片识图"), updateResult.encryptionFailedKeys)
        assertTrue(updateResult.warningMessage.orEmpty().contains("未明文保存"))
        assertEquals(oldDs, prefs.getString("ai_deepseek_api_key", null))
        assertEquals(oldStt, prefs.getString("ai_stt_api_key", null))
        assertEquals(oldVision, prefs.getString("ai_vision_api_key", null))
        assertFalse(prefs.data.values.any { it.toString().contains("fake-new-") })
        assertTrue(updateResult.savedSettings.ttsAutoSpeak)
        assertEquals("fake-orig-ds", updateResult.savedSettings.deepSeekApiKey)
        assertEquals("fake-orig-stt", updateResult.savedSettings.sttApiKey)
        assertEquals("fake-orig-vision", updateResult.savedSettings.visionApiKey)

        // 恢复后重试保存新密钥成功且均为密文
        encryptBlocked.set(false)
        val retryResult = preferences.saveAiSettings(
            AiSettings(
                deepSeekApiKey = "fake-new-ds-secret",
                sttApiKey = "fake-new-stt-secret",
                visionApiKey = "fake-new-vision-secret",
                ttsAutoSpeak = true,
            ),
        )
        assertTrue(retryResult.isSuccess)
        assertTrue(retryResult.encryptionFailedKeys.isEmpty())
        assertNull(retryResult.warningMessage)
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_deepseek_api_key", "")!!))
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_stt_api_key", "")!!))
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_vision_api_key", "")!!))
        assertEquals("fake-new-ds-secret", retryResult.savedSettings.deepSeekApiKey)
        assertEquals("fake-new-stt-secret", retryResult.savedSettings.sttApiKey)
        assertEquals("fake-new-vision-secret", retryResult.savedSettings.visionApiKey)
    }

    @Test
    fun savingUnrelatedSettingsWhileKeysUnreadablePreservesOldCiphertextUntilExplicitClear() {
        val key = generateTestAesKey()
        val keystoreDown = AtomicBoolean(false)
        val cipher = AesGcmSecretCipher { if (keystoreDown.get()) null else key }
        val prefs = InMemorySharedPreferences()
        val preferences = AndroidMemoPreferences(prefs, cipher)

        assertTrue(
            preferences.saveAiSettings(
                AiSettings(
                    deepSeekApiKey = "fake-keep-ds",
                    sttApiKey = "fake-keep-stt",
                    visionApiKey = "fake-keep-vision",
                ),
            ).isSuccess,
        )
        val origDs = prefs.getString("ai_deepseek_api_key", "").orEmpty()
        val origStt = prefs.getString("ai_stt_api_key", "").orEmpty()
        val origVision = prefs.getString("ai_vision_api_key", "").orEmpty()

        // 密钥暂时不可读时，保存无关设置（模型、语速、自动朗读、自动执行）绝不能清掉旧密文
        keystoreDown.set(true)
        val unreadableSnapshot = preferences.getAiSettings()
        assertTrue(unreadableSnapshot.hasUnreadableSecretKeys)

        val saveUnrelated = preferences.saveAiSettings(
            unreadableSnapshot.copy(
                deepSeekModel = "deepseek-reasoner",
                ttsAutoSpeak = true,
                ttsSpeechRate = 1.3f,
                aiAutoExecuteActions = true,
            ),
        )
        assertTrue(saveUnrelated.isSuccess)
        assertTrue(saveUnrelated.savedSettings.ttsAutoSpeak)
        assertTrue(saveUnrelated.savedSettings.aiAutoExecuteActions)
        assertEquals("deepseek-reasoner", saveUnrelated.savedSettings.deepSeekModel)
        assertEquals(origDs, prefs.getString("ai_deepseek_api_key", null))
        assertEquals(origStt, prefs.getString("ai_stt_api_key", null))
        assertEquals(origVision, prefs.getString("ai_vision_api_key", null))
        assertFalse(prefs.getBoolean("ai_deepseek_cleared", false))
        assertFalse(prefs.getBoolean("ai_vision_cleared", false))

        // 即使调用方未透传 UNREADABLE 状态、直接传入空密钥保存无关项，也不能误清不可读旧密文
        val saveFreshSnapshot = preferences.saveAiSettings(
            AiSettings(
                deepSeekModel = "deepseek-chat",
                ttsAutoSpeak = false,
            ),
        )
        assertTrue(saveFreshSnapshot.isSuccess)
        assertEquals(origDs, prefs.getString("ai_deepseek_api_key", null))
        assertEquals(origStt, prefs.getString("ai_stt_api_key", null))
        assertEquals(origVision, prefs.getString("ai_vision_api_key", null))

        // 仅当显式标记主动清除（clearDeepSeekKey = true）时，才清除指定项，且不影响其余两项旧密文
        val explicitClearDs = preferences.saveAiSettings(
            unreadableSnapshot.copy(clearDeepSeekKey = true),
        )
        assertTrue(explicitClearDs.isSuccess)
        assertEquals("", prefs.getString("ai_deepseek_api_key", null))
        assertTrue(prefs.getBoolean("ai_deepseek_cleared", false))
        assertEquals(SecretKeyState.EMPTY, explicitClearDs.savedSettings.deepSeekKeyState)
        assertEquals(origStt, prefs.getString("ai_stt_api_key", null))
        assertEquals(origVision, prefs.getString("ai_vision_api_key", null))
        assertEquals(SecretKeyState.UNREADABLE, explicitClearDs.savedSettings.sttKeyState)
        assertEquals(SecretKeyState.UNREADABLE, explicitClearDs.savedSettings.visionKeyState)

        // Keystore 恢复后，未被清除的 STT 与 Vision 旧密文应完整解密恢复，已主动清除的 DeepSeek 保持为空
        keystoreDown.set(false)
        val afterRecover = preferences.getAiSettings()
        assertEquals("", afterRecover.deepSeekApiKey)
        assertEquals(SecretKeyState.EMPTY, afterRecover.deepSeekKeyState)
        assertEquals("fake-keep-stt", afterRecover.sttApiKey)
        assertEquals(SecretKeyState.AVAILABLE, afterRecover.sttKeyState)
        assertEquals("fake-keep-vision", afterRecover.visionApiKey)
        assertEquals(SecretKeyState.AVAILABLE, afterRecover.visionKeyState)
    }

    @Test
    fun legacyPlaintextMigrationRetriesAfterTransientFailureAndNeverClobbersConcurrentUpdate() {
        // 0. 遗留明文首次读取遇到加密瞬时失败时保留原数据不丢失，故障恢复后重试成功升级密文
        val retryPrefs = InMemorySharedPreferences()
        retryPrefs.data["ai_deepseek_api_key"] = "fake-legacy-retry-plain"
        val key = generateTestAesKey()
        val realCipher = AesGcmSecretCipher { key }
        val encryptDown = AtomicBoolean(true)
        val retryCipher = object : SecretStringCipher {
            override fun encrypt(plaintext: String): String? =
                if (encryptDown.get()) null else realCipher.encrypt(plaintext)

            override fun decrypt(stored: String): String? = realCipher.decrypt(stored)
        }
        val retryPreferences = AndroidMemoPreferences(retryPrefs, retryCipher)
        val readBeforeRecover = retryPreferences.getAiSettings()
        assertEquals("fake-legacy-retry-plain", readBeforeRecover.deepSeekApiKey)
        assertEquals("fake-legacy-retry-plain", retryPrefs.getString("ai_deepseek_api_key", null))

        encryptDown.set(false)
        val readAfterRecover = retryPreferences.getAiSettings()
        assertEquals("fake-legacy-retry-plain", readAfterRecover.deepSeekApiKey)
        assertTrue(SecretEnvelopeCodec.isEncrypted(retryPrefs.getString("ai_deepseek_api_key", "")!!))
        assertEquals("fake-legacy-retry-plain", retryPreferences.getAiSettings().deepSeekApiKey)

        // 1. Compare-before-write：模拟加密回调期间底层偏好值被清空或替换为新密钥，旧迁移不得覆盖新值
        val prefs = InMemorySharedPreferences()
        prefs.data["ai_deepseek_api_key"] = "legacy-old-plain"
        val racingCipher = object : SecretStringCipher {
            override fun encrypt(plaintext: String): String? {
                if (plaintext == "legacy-old-plain") {
                    // 模拟在迁移写回前，偏好中的值已变更为新值（或被清空）
                    prefs.data["ai_deepseek_api_key"] = realCipher.encrypt("fake-brand-new-key")
                }
                return realCipher.encrypt(plaintext)
            }

            override fun decrypt(stored: String): String? = realCipher.decrypt(stored)
        }
        val preferences = AndroidMemoPreferences(prefs, racingCipher)
        val firstRead = preferences.getAiSettings()
        assertEquals("legacy-old-plain", firstRead.deepSeekApiKey)
        // 底层存储应保持 fake-brand-new-key，未被旧迁移覆写
        assertEquals("fake-brand-new-key", preferences.getAiSettings().deepSeekApiKey)

        // 2. 多线程并发：getAiSettings 明文迁移与 setAiSettings 清空/更新竞态下不得出现旧值回写覆盖
        val threadSafePrefs = object : SharedPreferences by InMemorySharedPreferences() {
            private val backing = java.util.concurrent.ConcurrentHashMap<String, Any>()
            override fun getString(key: String?, defValue: String?): String? =
                (if (key != null) backing[key] as? String else null) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean =
                (if (key != null) backing[key] as? Boolean else null) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float =
                (if (key != null) backing[key] as? Float else null) ?: defValue
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                private val updates = linkedMapOf<String, Any?>()
                override fun putString(k: String?, v: String?) = apply { if (k != null) updates[k] = v }
                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) updates[k] = v }
                override fun putInt(k: String?, v: Int) = apply { if (k != null) updates[k] = v }
                override fun putLong(k: String?, v: Long) = apply { if (k != null) updates[k] = v }
                override fun putFloat(k: String?, v: Float) = apply { if (k != null) updates[k] = v }
                override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) updates[k] = v }
                override fun remove(k: String?) = apply { if (k != null) updates[k] = null }
                override fun clear() = apply { backing.clear() }
                override fun commit(): Boolean { apply(); return true }
                override fun apply() {
                    updates.forEach { (k, v) -> if (v == null) backing.remove(k) else backing[k] = v }
                }
            }
        }
        val syncedPrefs = AndroidMemoPreferences(threadSafePrefs, realCipher)
        val pool = Executors.newFixedThreadPool(2)
        try {
            repeat(20) { i ->
                threadSafePrefs.edit().putString("ai_deepseek_api_key", "legacy-plain-$i").apply()
                val start = CountDownLatch(1)
                val done = CountDownLatch(2)
                val targetKey = if (i % 2 == 0) "" else "fake-final-$i"
                pool.execute {
                    start.await(2, TimeUnit.SECONDS)
                    syncedPrefs.getAiSettings()
                    done.countDown()
                }
                pool.execute {
                    start.await(2, TimeUnit.SECONDS)
                    syncedPrefs.setAiSettings(AiSettings(deepSeekApiKey = targetKey))
                    done.countDown()
                }
                start.countDown()
                assertTrue(done.await(5, TimeUnit.SECONDS))
                val finalKey = syncedPrefs.getAiSettings().deepSeekApiKey
                assertTrue(
                    "最终读取到的密钥应为最新写入值或未被旧明文覆盖的合法状态，实际: $finalKey",
                    finalKey == targetKey || finalKey == "legacy-plain-$i",
                )
                val rawEnd = threadSafePrefs.getString("ai_deepseek_api_key", "").orEmpty()
                if (rawEnd.isNotEmpty()) {
                    assertTrue(SecretEnvelopeCodec.isEncrypted(rawEnd))
                }
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private class StrictTypingSharedPreferences(
        private val backing: InMemorySharedPreferences = InMemorySharedPreferences(),
    ) : SharedPreferences by backing {
        val data: MutableMap<String, Any?>
            get() = backing.data

        override fun getString(key: String?, defValue: String?): String? {
            val value = (if (key != null) backing.data[key] else null) ?: return defValue
            return value as String
        }

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            val value = (if (key != null) backing.data[key] else null) ?: return defValues
            return (value as Set<String>).toMutableSet()
        }

        override fun getInt(key: String?, defValue: Int): Int {
            val value = (if (key != null) backing.data[key] else null) ?: return defValue
            return value as Int
        }

        override fun getLong(key: String?, defValue: Long): Long {
            val value = (if (key != null) backing.data[key] else null) ?: return defValue
            return value as Long
        }

        override fun getFloat(key: String?, defValue: Float): Float {
            val value = (if (key != null) backing.data[key] else null) ?: return defValue
            return value as Float
        }

        override fun getBoolean(key: String?, defValue: Boolean): Boolean {
            val value = (if (key != null) backing.data[key] else null) ?: return defValue
            return value as Boolean
        }
    }

    @Test
    fun aiSettingsAndSaveResultToStringRedactAllApiKeys() {
        val fakeDs = "sk-fake-ds-redact-123"
        val fakeStt = "sk-fake-stt-redact-456"
        val fakeVision = "sk-fake-vis-redact-789"
        val settings = AiSettings(
            deepSeekApiKey = fakeDs,
            sttApiKey = fakeStt,
            visionApiKey = fakeVision,
        )
        val saveResult = AiSettingsSaveResult(
            savedSettings = settings,
            encryptionFailedKeys = listOf("DeepSeek"),
        )

        val settingsText = settings.toString()
        val resultText = saveResult.toString()
        assertFalse(settingsText.contains(fakeDs))
        assertFalse(settingsText.contains(fakeStt))
        assertFalse(settingsText.contains(fakeVision))
        assertTrue(settingsText.contains("deepSeekApiKey=***"))
        assertTrue(settingsText.contains("sttApiKey=***"))
        assertTrue(settingsText.contains("visionApiKey=***"))

        assertFalse(resultText.contains(fakeDs))
        assertFalse(resultText.contains(fakeStt))
        assertFalse(resultText.contains(fakeVision))
        assertTrue(resultText.contains("deepSeekApiKey=***"))

        val emptyText = AiSettings().toString()
        assertTrue(emptyText.contains("deepSeekApiKey=,"))
        assertTrue(emptyText.contains("sttApiKey=,"))
        assertTrue(emptyText.contains("visionApiKey=,"))
    }

    @Test
    fun nonFiniteScrimAlphaAndTtsSpeechRateFallbackToFiniteDefaults() {
        val prefs = InMemorySharedPreferences()
        val preferences = AndroidMemoPreferences(prefs, AesGcmSecretCipher { generateTestAesKey() })

        for (badFloat in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            prefs.data["bg_scrim_alpha"] = badFloat
            prefs.data["ai_tts_speech_rate"] = badFloat
            val bg = preferences.getBackgroundSettings()
            val ai = preferences.getAiSettings()
            assertTrue(bg.scrimAlpha.isFinite())
            assertEquals(BackgroundSettings.DEFAULT_SCRIM_ALPHA, bg.scrimAlpha, 0.0001f)
            assertTrue(ai.ttsSpeechRate.isFinite())
            assertEquals(AiSettings.DEFAULT_TTS_SPEECH_RATE, ai.ttsSpeechRate, 0.0001f)

            preferences.setBackgroundSettings(BackgroundSettings(scrimAlpha = badFloat))
            val storedAlpha = prefs.getFloat("bg_scrim_alpha", Float.NaN)
            assertTrue(storedAlpha.isFinite())
            assertEquals(BackgroundSettings.DEFAULT_SCRIM_ALPHA, storedAlpha, 0.0001f)

            val savedAi = preferences.saveAiSettings(AiSettings(ttsSpeechRate = badFloat))
            val storedRate = prefs.getFloat("ai_tts_speech_rate", Float.NaN)
            assertTrue(storedRate.isFinite())
            assertEquals(AiSettings.DEFAULT_TTS_SPEECH_RATE, storedRate, 0.0001f)
            assertEquals(AiSettings.DEFAULT_TTS_SPEECH_RATE, savedAi.savedSettings.ttsSpeechRate, 0.0001f)
        }

        val inMemory = InMemoryMemoPreferences(
            backgroundSettings = BackgroundSettings(scrimAlpha = Float.NaN),
            aiSettings = AiSettings(ttsSpeechRate = Float.POSITIVE_INFINITY),
        )
        assertEquals(BackgroundSettings.DEFAULT_SCRIM_ALPHA, inMemory.getBackgroundSettings().scrimAlpha, 0.0001f)
        assertEquals(AiSettings.DEFAULT_TTS_SPEECH_RATE, inMemory.getAiSettings().ttsSpeechRate, 0.0001f)

        inMemory.setBackgroundSettings(BackgroundSettings(scrimAlpha = Float.NEGATIVE_INFINITY))
        inMemory.setAiSettings(AiSettings(ttsSpeechRate = Float.NaN))
        assertEquals(BackgroundSettings.DEFAULT_SCRIM_ALPHA, inMemory.getBackgroundSettings().scrimAlpha, 0.0001f)
        assertEquals(AiSettings.DEFAULT_TTS_SPEECH_RATE, inMemory.getAiSettings().ttsSpeechRate, 0.0001f)
    }

    @Test
    fun typeMismatchedSharedPreferencesEntriesReturnDefaultsWithoutClassCastException() {
        val strictPrefs = StrictTypingSharedPreferences()
        strictPrefs.data["note_sort_order"] = 123
        strictPrefs.data["note_layout_mode"] = true
        strictPrefs.data["search_history_json"] = 42
        strictPrefs.data["theme_mode"] = 99L
        strictPrefs.data["font_scale_mode"] = 1.5f
        strictPrefs.data["bg_preset"] = 7
        strictPrefs.data["bg_custom_image_path"] = false
        strictPrefs.data["bg_scrim_alpha"] = "not-a-float"
        strictPrefs.data["bg_anime_accent_enabled"] = "yes"
        strictPrefs.data["bg_custom_accent_argb"] = 0xFF112233L
        strictPrefs.data["bg_custom_secondary_argb"] = "0xFF445566"
        strictPrefs.data["ai_deepseek_api_key"] = 100
        strictPrefs.data["ai_deepseek_cleared"] = "true"
        strictPrefs.data["ai_deepseek_base_url"] = 200
        strictPrefs.data["ai_deepseek_model"] = false
        strictPrefs.data["ai_stt_base_url"] = 300
        strictPrefs.data["ai_stt_api_key"] = true
        strictPrefs.data["ai_stt_model"] = 400L
        strictPrefs.data["ai_vision_base_url"] = 500
        strictPrefs.data["ai_vision_api_key"] = 600
        strictPrefs.data["ai_vision_cleared"] = 1
        strictPrefs.data["ai_vision_model"] = 700
        strictPrefs.data["ai_tts_auto_speak"] = 1
        strictPrefs.data["ai_tts_speech_rate"] = "fast"
        strictPrefs.data["ai_auto_execute_actions"] = "no"
        strictPrefs.data["ai_workspace_chat_history_json"] = 999

        val testAesKey = generateTestAesKey()
        val preferences = AndroidMemoPreferences(strictPrefs, AesGcmSecretCipher { testAesKey })

        assertEquals(NoteSortOrder.UPDATED_DESC, preferences.getSortOrder())
        assertEquals(NoteLayoutMode.LIST, preferences.getLayoutMode())
        assertEquals(emptyList<String>(), preferences.getSearchHistory())
        assertEquals(ThemeMode.SYSTEM, preferences.getThemeMode())
        assertEquals(FontScaleMode.NORMAL, preferences.getFontScaleMode())

        val bg = preferences.getBackgroundSettings()
        assertEquals(BackgroundPreset.ANIME_SAKURA, bg.preset)
        assertEquals("", bg.customImagePath)
        assertEquals(BackgroundSettings.DEFAULT_SCRIM_ALPHA, bg.scrimAlpha, 0.0001f)
        assertTrue(bg.animeAccentEnabled)
        assertNull(bg.customAccentArgb)
        assertNull(bg.customSecondaryArgb)

        val ai = preferences.getAiSettings()
        assertEquals("", ai.sttApiKey)
        assertEquals(SecretKeyState.EMPTY, ai.sttKeyState)
        assertEquals(AiSettings.DEFAULT_STT_BASE_URL, ai.sttBaseUrl)
        assertEquals(AiSettings.DEFAULT_STT_MODEL, ai.sttModel)
        assertFalse(ai.ttsAutoSpeak)
        assertEquals(AiSettings.DEFAULT_TTS_SPEECH_RATE, ai.ttsSpeechRate, 0.0001f)
        assertFalse(ai.aiAutoExecuteActions)
        if (BuildConfig.LOCAL_DEEPSEEK_API_KEY.isBlank()) {
            assertEquals("", ai.deepSeekApiKey)
            assertEquals(AiSettings.DEFAULT_DEEPSEEK_BASE_URL, ai.deepSeekBaseUrl)
            assertEquals(AiSettings.DEFAULT_DEEPSEEK_MODEL, ai.deepSeekModel)
        }
        if (BuildConfig.LOCAL_VISION_API_KEY.isBlank()) {
            assertEquals("", ai.visionApiKey)
            assertEquals(AiSettings.DEFAULT_VISION_BASE_URL, ai.visionBaseUrl)
            assertEquals(AiSettings.DEFAULT_VISION_MODEL, ai.visionModel)
        }
        assertEquals("", preferences.getWorkspaceChatHistoryJson())

        // 即使底层存在类型损坏的旧密钥条目，覆盖保存新密钥也应正常加密写入而不抛 ClassCastException
        val recoveredSave = preferences.saveAiSettings(AiSettings(deepSeekApiKey = "fake-recovered-ds-key"))
        assertTrue(recoveredSave.isSuccess)
        assertEquals("fake-recovered-ds-key", recoveredSave.savedSettings.deepSeekApiKey)
    }

    @Test
    fun explicitClearWithNonEmptyReplacementKeySavesNewEncryptedKeyAndPreservesNoPlaintextGuarantee() {
        val oldCipher = AesGcmSecretCipher { generateTestAesKey() }
        val newKey = generateTestAesKey()
        val encryptDown = AtomicBoolean(false)
        val newRealCipher = AesGcmSecretCipher { newKey }
        val switchableCipher = object : SecretStringCipher {
            override fun encrypt(plaintext: String): String? =
                if (encryptDown.get()) null else newRealCipher.encrypt(plaintext)

            override fun decrypt(stored: String): String? = newRealCipher.decrypt(stored)
        }

        val prefs = InMemorySharedPreferences()
        val unreadableDs = oldCipher.encrypt("fake-old-unreadable-ds")!!
        val unreadableStt = oldCipher.encrypt("fake-old-unreadable-stt")!!
        val unreadableVision = oldCipher.encrypt("fake-old-unreadable-vis")!!
        prefs.data["ai_deepseek_api_key"] = unreadableDs
        prefs.data["ai_stt_api_key"] = unreadableStt
        prefs.data["ai_vision_api_key"] = unreadableVision

        val preferences = AndroidMemoPreferences(prefs, switchableCipher)

        // 加密不可用时，即使 clear*Key = true 但提交了非空替换密钥，也严禁明文回退并保留旧密文
        encryptDown.set(true)
        val failedReplace = preferences.saveAiSettings(
            AiSettings(
                deepSeekApiKey = "fake-new-replacement-ds",
                deepSeekKeyState = SecretKeyState.UNREADABLE,
                clearDeepSeekKey = true,
            ),
        )
        assertFalse(failedReplace.isSuccess)
        assertEquals(listOf("DeepSeek"), failedReplace.encryptionFailedKeys)
        assertEquals(unreadableDs, prefs.getString("ai_deepseek_api_key", null))
        assertFalse(prefs.data.values.any { it.toString().contains("fake-new-replacement-ds") })

        // 加密恢复后，同时带 clear*Key = true 与非空新密钥时应加密保存新密钥而非丢弃清空
        encryptDown.set(false)
        val replaced = preferences.saveAiSettings(
            AiSettings(
                deepSeekApiKey = "fake-new-replacement-ds",
                sttApiKey = "fake-new-replacement-stt",
                visionApiKey = "fake-new-replacement-vis",
                deepSeekKeyState = SecretKeyState.UNREADABLE,
                sttKeyState = SecretKeyState.UNREADABLE,
                visionKeyState = SecretKeyState.UNREADABLE,
                clearDeepSeekKey = true,
                clearSttKey = true,
                clearVisionKey = true,
            ),
        )
        assertTrue(replaced.isSuccess)
        assertEquals("fake-new-replacement-ds", replaced.savedSettings.deepSeekApiKey)
        assertEquals("fake-new-replacement-stt", replaced.savedSettings.sttApiKey)
        assertEquals("fake-new-replacement-vis", replaced.savedSettings.visionApiKey)
        assertEquals(SecretKeyState.AVAILABLE, replaced.savedSettings.deepSeekKeyState)
        assertEquals(SecretKeyState.AVAILABLE, replaced.savedSettings.sttKeyState)
        assertEquals(SecretKeyState.AVAILABLE, replaced.savedSettings.visionKeyState)
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_deepseek_api_key", "").orEmpty()))
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_stt_api_key", "").orEmpty()))
        assertTrue(SecretEnvelopeCodec.isEncrypted(prefs.getString("ai_vision_api_key", "").orEmpty()))
        assertFalse(prefs.getBoolean("ai_deepseek_cleared", true))
        assertFalse(prefs.getBoolean("ai_vision_cleared", true))
    }

    @Test
    fun intentionalClearingOfAvailableKeySucceedsDuringTransientKeystoreHiccupAndDoesNotResurrect() {
        val key = generateTestAesKey()
        val keystoreDown = AtomicBoolean(false)
        val cipher = AesGcmSecretCipher { if (keystoreDown.get()) null else key }
        val prefs = InMemorySharedPreferences()
        val preferences = AndroidMemoPreferences(prefs, cipher)

        assertTrue(
            preferences.saveAiSettings(
                AiSettings(
                    deepSeekApiKey = "fake-revoke-ds",
                    sttApiKey = "fake-revoke-stt",
                    visionApiKey = "fake-revoke-vis",
                ),
            ).isSuccess,
        )

        val loaded = preferences.getAiSettings()
        assertEquals(SecretKeyState.AVAILABLE, loaded.deepSeekKeyState)
        assertEquals(SecretKeyState.AVAILABLE, loaded.sttKeyState)
        assertEquals(SecretKeyState.AVAILABLE, loaded.visionKeyState)

        // 保存时遇到瞬时 Keystore 抖动，用户主动清空先前可读（AVAILABLE）的密钥应立即清除
        keystoreDown.set(true)
        val cleared = preferences.saveAiSettings(
            loaded.copy(
                deepSeekApiKey = "",
                sttApiKey = "",
                visionApiKey = "",
            ),
        )
        assertTrue(cleared.isSuccess)
        assertEquals("", cleared.savedSettings.deepSeekApiKey)
        assertEquals("", cleared.savedSettings.sttApiKey)
        assertEquals("", cleared.savedSettings.visionApiKey)
        assertEquals(SecretKeyState.EMPTY, cleared.savedSettings.deepSeekKeyState)
        assertEquals(SecretKeyState.EMPTY, cleared.savedSettings.sttKeyState)
        assertEquals(SecretKeyState.EMPTY, cleared.savedSettings.visionKeyState)
        assertEquals("", prefs.getString("ai_deepseek_api_key", null))
        assertEquals("", prefs.getString("ai_stt_api_key", null))
        assertEquals("", prefs.getString("ai_vision_api_key", null))
        assertTrue(prefs.getBoolean("ai_deepseek_cleared", false))
        assertTrue(prefs.getBoolean("ai_vision_cleared", false))

        // Keystore 恢复后，被清空的密钥绝不复活
        keystoreDown.set(false)
        val afterRecover = preferences.getAiSettings()
        assertEquals("", afterRecover.deepSeekApiKey)
        assertEquals("", afterRecover.sttApiKey)
        assertEquals("", afterRecover.visionApiKey)
        assertEquals(SecretKeyState.EMPTY, afterRecover.deepSeekKeyState)
        assertEquals(SecretKeyState.EMPTY, afterRecover.sttKeyState)
        assertEquals(SecretKeyState.EMPTY, afterRecover.visionKeyState)
    }
}
