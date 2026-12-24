package app.helper

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.map
import org.json.JSONObject

data class Cfg(
    val key: String = "", val model: String = "", val size: Int = 56, val alpha: Float = .65f,
    val text: Int = 15, val winAlpha: Float = .95f, val length: Int = 0, val lang: Int = 0,
    val x: Int = 0, val y: Int = 400, val keepLast: Boolean = true, val last: String = "",
    val mode: Int = 1, val card: Boolean = false, val explain: Boolean = true, val vibrate: Boolean = true,
    val copyLong: Boolean = false, val glass: Boolean = true, val snow: Boolean = true, val history: String = "[]"
) {
    fun json() = JSONObject().put("key", key).put("model", model).put("size", size).put("alpha", alpha.toDouble())
        .put("text", text).put("winAlpha", winAlpha.toDouble()).put("length", length).put("lang", lang)
        .put("x", x).put("y", y).put("keepLast", keepLast).put("last", last)
        .put("mode", mode).put("card", card).put("explain", explain).put("vibrate", vibrate)
        .put("copyLong", copyLong).put("glass", glass).put("snow", snow).put("history", history).toString()
    companion object {
        fun parse(s: String?): Cfg {
            val j = JSONObject(s ?: return Cfg())
            return Cfg(j.optString("key"), j.optString("model"), j.optInt("size", 56), j.optDouble("alpha", .65).toFloat(),
                j.optInt("text", 15), j.optDouble("winAlpha", .95).toFloat(), j.optInt("length"), j.optInt("lang"),
                j.optInt("x"), j.optInt("y", 400), j.optBoolean("keepLast", true), j.optString("last"),
                j.optInt("mode", 1), j.optBoolean("card"), j.optBoolean("explain", true), j.optBoolean("vibrate", true),
                j.optBoolean("copyLong"), j.optBoolean("glass", true), j.optBoolean("snow", true), j.optString("history", "[]"))
        }
    }
}

private val Context.store by preferencesDataStore("settings")

class SettingsRepository(private val c: Context) {
    private val k = stringPreferencesKey("cfg")
    val flow = c.store.data.map { Cfg.parse(it[k]) }
    suspend fun update(f: (Cfg) -> Cfg) { c.store.edit { it[k] = f(Cfg.parse(it[k])).json() } }
}

/** API-ключ шифруется AES-GCM ключом из Android Keystore. */
object Crypto {
    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("api", null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("api", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun encrypt(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
        return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }
    fun decrypt(s: String): String = runCatching {
        val b = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrDefault("")
}
