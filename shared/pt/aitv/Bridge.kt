package pt.aitv

import java.io.*
import java.net.*
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

// Each request must answer a fresh server nonce. Distinct direction bytes
// bind both AEAD records to this exchange and prevent reflection or replay.
object Bridge {
    const val PORT = 38746
    private val rng = SecureRandom()
    fun newCode() = ByteArray(16).also(rng::nextBytes).joinToString("") { "%02X".format(it) }
    fun valid(key: String) = key.matches(Regex("[0-9A-Fa-f]{32}"))
    private fun cipher(key: String, challenge: ByteArray, reply: Boolean, iv: ByteArray, mode: Int): Cipher {
        require(valid(key))
        val secret = SecretKeySpec(key.chunked(2).map { it.toInt(16).toByte() }.toByteArray(),"AES")
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode,secret,GCMParameterSpec(128,iv))
            updateAAD(challenge + (if (reply) 1 else 0).toByte())
        }
    }
    private fun Socket.send(key: String, nonce: ByteArray, reply: Boolean, obj: JSONObject) {
        val iv = ByteArray(12).also(rng::nextBytes)
        val data = cipher(key,nonce,reply,iv,Cipher.ENCRYPT_MODE).doFinal(obj.toString().toByteArray())
        DataOutputStream(getOutputStream()).run { write(iv); writeInt(data.size); write(data); flush() }
    }
    private fun Socket.read(key: String, nonce: ByteArray, reply: Boolean): JSONObject {
        val input = DataInputStream(getInputStream())
        val iv = ByteArray(12).also(input::readFully)
        val length = input.readInt()
        require(length in 17..4096)
        val data = ByteArray(length).also(input::readFully)
        return JSONObject(cipher(key,nonce,reply,iv,Cipher.DECRYPT_MODE).doFinal(data).decodeToString())
    }
    fun serve(socket: Socket, key: String, handle: (JSONObject) -> JSONObject) {
        socket.soTimeout = 2400
        val nonce = ByteArray(24).also(rng::nextBytes)
        socket.getOutputStream().write(nonce)
        val result = handle(socket.read(key,nonce,false))
        socket.send(key,nonce,true,result)
    }
    fun call(tv: Tv, op: String, pkg: String = "", arg: String = ""): JSONObject? {
        if (!valid(tv.extra)) return null
        return runCatching {
            Socket().use {
                it.connect(InetSocketAddress(privateAddress(tv.host),PORT),1100)
                it.soTimeout = 5200
                val nonce = ByteArray(24).also(DataInputStream(it.getInputStream())::readFully)
                it.send(tv.extra,nonce,false,JSONObject().put("op",op).put("pkg",pkg).put("arg",arg))
                it.read(tv.extra,nonce,true)
            }
        }.getOrNull()
    }
}
