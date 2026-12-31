package dev.yafin.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.InvalidAlgorithmParameterException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.IllegalBlockSizeException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString

/** The password is never persisted. The access token is encrypted with Android Keystore. */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("connection", Context.MODE_PRIVATE)
    val deviceId: String = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString("device_id", it).apply()
    }

    @Synchronized
    fun load(): Session? {
        val payload = prefs.getString("session", null) ?: return null
        val key = getExistingKey() ?: return discardSession()
        return try {
            val parts = payload.split(':')
            require(parts.size == 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            WireJson.decodeFromString<Session>(String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8))
        } catch (_: BadPaddingException) {
            discardSession()
        } catch (_: IllegalBlockSizeException) {
            discardSession()
        } catch (_: InvalidAlgorithmParameterException) {
            discardSession()
        } catch (_: IllegalArgumentException) {
            discardSession()
        }
    }

    @Synchronized
    fun save(session: Session) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(WireJson.encodeToString(session).toByteArray(Charsets.UTF_8))
        val payload = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
        if (!prefs.edit().putString("session", payload).commit()) throw ApiException("无法保存登录信息，请检查设备存储空间")
    }

    @Synchronized
    fun clear() { prefs.edit().remove("session").apply() }

    private fun discardSession(): Session? {
        clear()
        return null
    }

    private fun getExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }

    companion object { private const val KEY_ALIAS = "yafin_session_v1" }
}

enum class HeroPosterMode(val id: String, val label: String, val badge: String) {
    LATEST("latest", "最新 3 部", "最新推荐"),
    RANDOM("random", "随机选取", "随机推荐");

    companion object {
        const val COUNT = 3
        fun fromId(id: String?): HeroPosterMode = entries.firstOrNull { it.id == id } ?: LATEST
    }
}

data class PlayerPreferences(
    val forceTranscode: Boolean = false,
    val subtitleLanguage: String = "zh",
    val maxBitrate: Int = 80_000_000,
    val speed: Float = 1f,
    val autoPip: Boolean = false,
    val hdrMode: String = "auto",
    val themeMode: String = "light",
    val themeColor: String = "green",
    val heroPosterMode: String = HeroPosterMode.LATEST.id,
)

class PreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(PlayerPreferences(
        forceTranscode = prefs.getBoolean("transcode", false),
        subtitleLanguage = prefs.getString("subtitles", "zh") ?: "zh",
        maxBitrate = prefs.getInt("bitrate", 80_000_000),
        speed = prefs.getFloat("speed", 1f),
        autoPip = prefs.getBoolean("pip", false),
        hdrMode = prefs.getString("hdr_mode", "auto") ?: "auto",
        themeMode = prefs.getString("theme_mode", "light") ?: "light",
        themeColor = prefs.getString("theme_color", "green") ?: "green",
        heroPosterMode = prefs.getString("hero_poster_mode", HeroPosterMode.LATEST.id) ?: HeroPosterMode.LATEST.id,
    ))
    val state = mutable.asStateFlow()

    @Synchronized
    fun update(transform: (PlayerPreferences) -> PlayerPreferences) {
        val value = transform(mutable.value)
        prefs.edit().putBoolean("transcode", value.forceTranscode).putString("subtitles", value.subtitleLanguage)
            .putInt("bitrate", value.maxBitrate).putFloat("speed", value.speed).putBoolean("pip", value.autoPip)
            .putString("hdr_mode", value.hdrMode).putString("theme_mode", value.themeMode)
            .putString("theme_color", value.themeColor).putString("hero_poster_mode", value.heroPosterMode).apply()
        mutable.value = value
    }
}
