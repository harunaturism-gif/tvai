package pt.aitv

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject
import java.net.Socket
import java.io.*
import javax.crypto.Cipher
import javax.crypto.spec.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class BridgeTest {
    @Test fun challengeIsSingleUse() {
        val secret = Bridge.newCode()
        val key = SecretKeySpec(secret.chunked(2).map { it.toInt(16).toByte() }.toByteArray(),"AES")
        var saved: ByteArray? = null
        var processed = 0
        fun session(): ByteArray {
            val out = ByteArrayOutputStream()
            val fake = object : Socket() {
                override fun setSoTimeout(timeout: Int) = Unit
                override fun getOutputStream() = out
                override fun getInputStream(): InputStream {
                    if (saved == null) {
                        val enc = Cipher.getInstance("AES/GCM/NoPadding")
                        enc.init(Cipher.ENCRYPT_MODE,key)
                        enc.updateAAD(out.toByteArray()+0.toByte())
                        val encrypted = enc.doFinal("""{"op":"status"}""".toByteArray())
                        val data = ByteArrayOutputStream()
                        DataOutputStream(data).use { it.write(enc.iv); it.writeInt(encrypted.size); it.write(encrypted) }
                        saved = data.toByteArray()
                    }
                    return saved!!.inputStream()
                }
            }
            Bridge.serve(fake,secret) {
                assertEquals("status",it.getString("op"))
                processed++
                JSONObject().put("ok",true)
            }
            return out.toByteArray()
        }
        val response = DataInputStream(session().inputStream())
        val nonce = ByteArray(24).also(response::readFully)
        val iv = ByteArray(12).also(response::readFully)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,iv))
        cipher.updateAAD(nonce+1.toByte())
        val reply = cipher.doFinal(ByteArray(response.readInt()).also(response::readFully))
        assertTrue(JSONObject(reply.decodeToString()).getBoolean("ok"))
        assertTrue(runCatching { session() }.isFailure)
        assertEquals(1,processed)
    }
}
