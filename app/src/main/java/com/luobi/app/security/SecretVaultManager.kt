package com.luobi.app.security

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.view.Window
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.WeakHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 账号密码卡片结构化明文（仅存在于内存中；落盘时整体 AES-256-GCM 加密存入 content 列）。
 */
data class SecretAccountPayload(
    val url: String = "",
    val account: String = "",
    val password: String = "",
    val note: String = "",
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("url", url)
            put("account", account)
            put("password", password)
            put("note", note)
        }.toString()
    }

    companion object {
        fun fromJsonString(raw: String): SecretAccountPayload {
            if (raw.isBlank()) return SecretAccountPayload()
            return try {
                val obj = JSONObject(raw)
                SecretAccountPayload(
                    url = obj.optString("url", ""),
                    account = obj.optString("account", ""),
                    password = obj.optString("password", ""),
                    note = obj.optString("note", ""),
                )
            } catch (_: Exception) {
                SecretAccountPayload(note = raw)
            }
        }
    }
}

/**
 * 跨设备可恢复的本地加密引擎：
 * - 密钥派生：PBKDF2WithHmacSHA256 (150,000 iterations, 16-byte random salt, 256-bit key)
 * - 对称加密：AES-256-GCM (每次加密独立 12-byte 随机 IV, 128-bit auth tag)
 * - 不依赖单台设备的硬件 Keystore 加密业务密文，导出 .zip 换机后凭同一主口令即可完整还原解密。
 * - 严禁任何日志打印明文口令、密码或解密正文。
 */
object VaultCrypto {
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 150_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val VERIFIER_MAGIC = "LUOBI_VAULT_VERIFIER_V1"
    const val CIPHER_PREFIX = "ENC_V1:"

    private val secureRandom = SecureRandom()

    fun generateSaltBase64(): String {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        return Base64.getEncoder().encodeToString(salt)
    }

    fun deriveMasterKey(passphrase: CharArray, saltBase64: String): ByteArray {
        val salt = Base64.getDecoder().decode(saltBase64)
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun createVerifier(masterKey: ByteArray): String {
        return encryptString(VERIFIER_MAGIC, masterKey)
    }

    fun verifyMasterKey(masterKey: ByteArray, verifierCiphertext: String): Boolean {
        if (verifierCiphertext.isBlank()) return false
        val plain = decryptString(verifierCiphertext, masterKey) ?: return false
        return plain == VERIFIER_MAGIC
    }

    fun isEncryptedPayload(text: String): Boolean = text.startsWith(CIPHER_PREFIX)

    fun encryptString(plainText: String, masterKey: ByteArray): String {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(masterKey, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return CIPHER_PREFIX + Base64.getEncoder().encodeToString(combined)
    }

    fun decryptString(encodedCipher: String, masterKey: ByteArray): String? {
        if (encodedCipher.isEmpty()) return ""
        if (!encodedCipher.startsWith(CIPHER_PREFIX)) return encodedCipher
        return try {
            val payload = Base64.getDecoder().decode(encodedCipher.removePrefix(CIPHER_PREFIX))
            if (payload.size <= GCM_IV_BYTES) return null
            val iv = payload.copyOfRange(0, GCM_IV_BYTES)
            val cipherBytes = payload.copyOfRange(GCM_IV_BYTES, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val keySpec = SecretKeySpec(masterKey, "AES")
            cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun wipeBytes(bytes: ByteArray?) {
        bytes?.fill(0)
    }
}

/**
 * 仅用于本机可选「生物识别快捷解锁」的 Keystore 包装层：
 * 仅包装短期派生出的 masterKey 供本机免输口令快捷解锁；
 * .zip 备份时不会导出此包装值，换机后仍由 PBKDF2 + 主口令 100% 跨设备还原。
 */
object LocalBiometricKeyWrapper {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "luobi_biometric_wrap_v1"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private fun getOrCreateWrapKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun wrapMasterKey(masterKey: ByteArray): String? {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateWrapKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(masterKey)
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            Base64.getEncoder().encodeToString(combined)
        } catch (_: Exception) {
            null
        }
    }

    fun unwrapMasterKey(wrappedBase64: String): ByteArray? {
        if (wrappedBase64.isBlank()) return null
        return try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val secretKey = ks.getKey(KEY_ALIAS, null) as? SecretKey ?: return null
            val combined = Base64.getDecoder().decode(wrappedBase64)
            if (combined.size <= GCM_IV_BYTES) return null
            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val data = combined.copyOfRange(GCM_IV_BYTES, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(data)
        } catch (_: Exception) {
            null
        }
    }

    fun clearWrapKey() {
        try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) {
                ks.deleteEntry(KEY_ALIAS)
            }
        } catch (_: Exception) {
        }
    }
}

/**
 * 内存态私密锁会话管理器：
 * - 密钥仅短期缓存在内存，切后台超时自动清零并重锁
 * - 不落盘明文口令，不输出日志
 */
class SecretVaultManager {
    private val lockObj = Any()
    private var cachedMasterKey: ByteArray? = null
    private var backgroundedElapsedMs: Long? = null

    @Volatile
    private var autoLockSeconds: Int = 180

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    fun updateAutoLockSeconds(seconds: Int) {
        autoLockSeconds = seconds.coerceAtLeast(0)
    }

    fun isCurrentlyUnlocked(): Boolean = synchronized(lockObj) { cachedMasterKey != null }

    suspend fun setupPassphrase(passphrase: String): Pair<String, String> = withContext(Dispatchers.Default) {
        val salt = VaultCrypto.generateSaltBase64()
        val chars = passphrase.toCharArray()
        val key = try {
            VaultCrypto.deriveMasterKey(chars, salt)
        } finally {
            chars.fill('\u0000')
        }
        val verifier = VaultCrypto.createVerifier(key)
        setUnlockedKey(key)
        salt to verifier
    }

    suspend fun unlockWithPassphrase(
        passphrase: String,
        saltBase64: String,
        verifierCiphertext: String,
    ): Boolean = withContext(Dispatchers.Default) {
        if (saltBase64.isBlank() || verifierCiphertext.isBlank()) return@withContext false
        val chars = passphrase.toCharArray()
        val candidate = try {
            VaultCrypto.deriveMasterKey(chars, saltBase64)
        } finally {
            chars.fill('\u0000')
        }
        val ok = VaultCrypto.verifyMasterKey(candidate, verifierCiphertext)
        if (ok) {
            setUnlockedKey(candidate)
            true
        } else {
            VaultCrypto.wipeBytes(candidate)
            false
        }
    }

    fun unlockWithWrappedBiometricKey(
        wrappedBase64: String,
        verifierCiphertext: String,
    ): Boolean {
        val candidate = LocalBiometricKeyWrapper.unwrapMasterKey(wrappedBase64) ?: return false
        val ok = VaultCrypto.verifyMasterKey(candidate, verifierCiphertext)
        return if (ok) {
            setUnlockedKey(candidate)
            true
        } else {
            VaultCrypto.wipeBytes(candidate)
            false
        }
    }

    fun wrapCurrentMasterKeyForBiometric(): String? = synchronized(lockObj) {
        val key = cachedMasterKey ?: return null
        LocalBiometricKeyWrapper.wrapMasterKey(key)
    }

    fun encrypt(plainText: String): String? = synchronized(lockObj) {
        val key = cachedMasterKey ?: return null
        VaultCrypto.encryptString(plainText, key)
    }

    fun decrypt(cipherText: String): String? = synchronized(lockObj) {
        val key = cachedMasterKey ?: return null
        VaultCrypto.decryptString(cipherText, key)
    }

    fun snapshotKeyCopy(): ByteArray? = synchronized(lockObj) {
        cachedMasterKey?.copyOf()
    }

    fun replaceUnlockedKey(newKey: ByteArray) {
        setUnlockedKey(newKey)
    }

    private fun setUnlockedKey(newKey: ByteArray) {
        synchronized(lockObj) {
            VaultCrypto.wipeBytes(cachedMasterKey)
            cachedMasterKey = newKey
            backgroundedElapsedMs = null
            _isUnlocked.value = true
        }
    }

    fun lock() {
        synchronized(lockObj) {
            VaultCrypto.wipeBytes(cachedMasterKey)
            cachedMasterKey = null
            backgroundedElapsedMs = null
            _isUnlocked.value = false
        }
    }

    fun onAppBackgrounded() {
        val lockImmediately = synchronized(lockObj) {
            if (cachedMasterKey == null) {
                false
            } else if (autoLockSeconds <= 0) {
                true
            } else {
                backgroundedElapsedMs = SystemClock.elapsedRealtime()
                false
            }
        }
        if (lockImmediately) {
            // 「立即上锁」在离开前台瞬间即刻清零内存密钥，回前台绝无明文闪现
            lock()
        }
    }

    fun onAppForegrounded(overrideAutoLockSeconds: Int? = null) {
        val limitSeconds = (overrideAutoLockSeconds ?: autoLockSeconds).coerceAtLeast(0)
        val shouldLock = synchronized(lockObj) {
            if (cachedMasterKey == null) {
                backgroundedElapsedMs = null
                false
            } else {
                val bg = backgroundedElapsedMs
                backgroundedElapsedMs = null
                if (bg == null) {
                    false
                } else {
                    val elapsedMs = (SystemClock.elapsedRealtime() - bg).coerceAtLeast(0L)
                    limitSeconds <= 0 || elapsedMs >= limitSeconds * 1000L
                }
            }
        }
        if (shouldLock) {
            lock()
        }
    }
}

/**
 * 生物识别 / 设备凭据快捷解锁助手（BiometricPrompt）。
 */
object BiometricAuthHelper {
    private const val ALLOWED_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canUseBiometric(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String = "验证身份以解锁私密资料",
        subtitle: String = "使用指纹、面容或锁屏密码快捷解锁",
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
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
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        onError(errString.toString())
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}

/**
 * 安全剪贴板工具：
 * 复制密码等敏感内容时，自动标记 Android 13+ ClipDescription.EXTRA_IS_SENSITIVE，
 * 避免系统剪贴板弹窗预览明文泄露。
 */
object ClipboardHelper {
    fun copyText(
        context: Context,
        label: String,
        text: String,
        isSensitive: Boolean = false,
    ) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        if (isSensitive) {
            val extras = PersistableBundle().apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                } else {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
            clip.description.extras = extras
        }
        clipboard.setPrimaryClip(clip)
    }
}

fun Context.findFragmentActivity(): FragmentActivity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is FragmentActivity) return cur
        cur = cur.baseContext
    }
    return cur as? FragmentActivity
}

fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return cur as? Activity
}

private object SecureWindowRefCounter {
    private val counts = WeakHashMap<Window, Int>()

    fun acquire(window: Window) {
        val next = (counts[window] ?: 0) + 1
        counts[window] = next
        if (next == 1) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun release(window: Window) {
        val prev = counts[window] ?: 0
        val next = (prev - 1).coerceAtLeast(0)
        if (next == 0) {
            counts.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            counts[window] = next
        }
    }
}

/**
 * 动态防截屏与多任务缩略图防泄露（FLAG_SECURE）：
 * - 进入私密文档/密码卡片详情页或解锁弹窗时开启，退出后通过引用计数精准归零关闭，不影响普通页面截屏。
 * - 同时覆盖宿主 Activity Window 与当前 Compose Dialog/BottomSheet 所在 Window。
 */
@Composable
fun SecureScreenEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        if (!enabled) {
            onDispose { }
        } else {
            val windows = linkedSetOf<Window>()
            (view.parent as? DialogWindowProvider)?.window?.let { windows.add(it) }
            view.context.findActivity()?.window?.let { windows.add(it) }

            windows.forEach { win -> SecureWindowRefCounter.acquire(win) }
            onDispose {
                windows.forEach { win -> SecureWindowRefCounter.release(win) }
            }
        }
    }
}
