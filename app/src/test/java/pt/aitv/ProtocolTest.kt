package pt.aitv

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.math.BigInteger
import java.security.*
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAPublicKeySpec

// Reference packets serialized independently with androidtvremote2 0.3.3.
class ProtocolTest {
    init { JvmStrings.load() }
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    @Test fun receivedAndSent() {
        var sent = byteArrayOf()
        val remote = RemoteV2 { sent=it }
        fun read(data: String) = remote.receive(Packet(hex(data)))
        read("0a0308ff07")
        assertEquals(615,remote.state.features)
        read("120308e704")
        assertArrayEquals(hex("120308e704"),sent)
        read("c202020801")
        assertTrue(remote.state.ready)
        assertEquals(true,remote.state.on)
        read("a2011b0a15080e6211636f6d2e6e6574666c69782e6e696e6a6112020803")
        assertEquals("com.netflix.ninja",remote.state.app)
        read("920306306438114001")
        assertEquals(17,remote.state.volume)
        assertEquals(100,remote.state.max)
        assertEquals(true,remote.state.muted)
        read("4203089701")
        assertArrayEquals(hex("4a03089701"),sent)
        remote.key(25)
        assertArrayEquals(hex("520408191003"),sent)
        remote.launch("netflix://")
        assertArrayEquals(hex("d2050c0a0a6e6574666c69783a2f2f"),sent)
        remote.type("tv")
        assertArrayEquals(hex("aa0112080e10031a0c08011208080210021a027476"),sent)
    }
    @Test fun handshake() {
        val input = hex("07080210c8015a0008080210c801a2010008080210c801fa01002a080210c801ca02220a20")+ByteArray(32)
        val out = ByteArrayOutputStream()
        val io = Framed(input.inputStream(),out)
        io.requestPin()
        io.confirm(ByteArray(32))
        assertArrayEquals(hex("23080210c801521c0a0961747672656d6f7465120f414920545620417373697374616e74"),out.toByteArray().take(36).toByteArray())
    }
    @Test fun pinDigest() {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val a = kp.generateKeyPair().public as RSAPublicKey
        val b = kp.generateKeyPair().public as RSAPublicKey
        fun enc(k: RSAPublicKey) = k.modulus.toByteArray().takeLast(256).toByteArray() + hex("010001")
        val hash = MessageDigest.getInstance("SHA-256").digest(enc(a)+enc(b)+hex("00fe"))
        val pin = "%02x00fe".format(hash.first())
        assertArrayEquals(hash,pairingHash(a,b,pin))
        val bad = if (pin.startsWith('0')) "1" else "0"
        assertTrue(runCatching { pairingHash(a,b,bad+pin.drop(1)) }.isFailure)
    }
    @Test fun rejectOversize() {
        val io = Framed(hex("ffffffff07").inputStream(),ByteArrayOutputStream())
        assertTrue(runCatching { io.read() }.exceptionOrNull() is IllegalArgumentException)
    }
}
