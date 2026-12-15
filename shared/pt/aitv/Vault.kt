package pt.aitv

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.*
import java.security.*
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.*
import javax.security.auth.x500.X500Principal

data class Tv(val name: String, val host: String, val pin: String = "", val port: Int = 6466, val extra: String = "", val rsaV2: Boolean = false) {
    fun json() = JSONObject().put("name", name).put("host", host).put("pin", pin).put("port", port).put("extra", extra).put("rsaV2",rsaV2)
    companion object {
        fun from(o: JSONObject) = Tv(o.getString("name"), o.getString("host"), o.getString("pin"),
            o.optInt("port",6466),o.optString("extra"),o.optBoolean("rsaV2"))
    }
}
fun privateAddress(host: String): InetAddress {
    require(host.matches(Regex("""(?:\d{1,3}\.){3}\d{1,3}""")) && host.split(".").all { it.toInt() <= 255 })
    val ip = InetAddress.getByAddress(host.split(".").map { it.toInt().toByte() }.toByteArray())
    require(ip.isSiteLocalAddress && !ip.isLoopbackAddress) { "É necessário um IPv4 privado." }
    return ip
}

internal fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
internal fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("private", Context.MODE_PRIVATE)
    private val key by lazy {
        synchronized(Vault::class.java) {
            store().getKey("vault",null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder("vault", PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                    .setBlockModes(BLOCK_MODE_GCM).setEncryptionPaddings(ENCRYPTION_PADDING_NONE).setKeySize(256).build())
                generateKey()
            }
        }
    }
    fun get(id: String): String = runCatching {
        val raw = Base64.decode(prefs.getString(id,null) ?: return "",Base64.DEFAULT)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,raw,0,12))
        c.updateAAD(id.toByteArray())
        c.doFinal(raw,12,raw.size-12).decodeToString()
    }.getOrDefault("")
    fun put(id: String, value: String) {
        if (value.isEmpty()) { prefs.edit().remove(id).apply(); return }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,key)
        c.updateAAD(id.toByteArray())
        prefs.edit().putString(id,b64(c.iv + c.doFinal(value.toByteArray()))).apply()
    }
    fun devices(): List<Tv> = runCatching {
        val list = JSONArray(get("devices").ifEmpty { "[]" })
        List(list.length()) { Tv.from(list.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    fun save(tvs: List<Tv>) = put("devices", JSONArray(tvs.map(Tv::json)).toString())
}

