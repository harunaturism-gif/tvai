package pt.aitv

import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Test
import org.junit.Assert.*
import java.net.InetAddress
import javax.net.ssl.*
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class ClientIdentityTest {
    init { JvmStrings.load() }
    @Test fun mutualTlsAfterRestore() {
        val client = ClientIdentity.create()
        val entry = ClientIdentity.restore(client.certificatePem()+client.privateKeyPkcs8Pem())
        assertEquals("PKCS#8",entry.privateKey.format)
        val server = ClientIdentity.create()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(server)
            .addTrustedCertificate(client.certificate).build()
        val clientTls = HandshakeCertificates.Builder().heldCertificate(
            HeldCertificate(java.security.KeyPair(entry.certificate.publicKey,entry.privateKey),client.certificate))
            .addTrustedCertificate(server.certificate).build()
        val host = InetAddress.getLoopbackAddress()
        (serverTls.sslContext().serverSocketFactory.createServerSocket(0,1,host) as SSLServerSocket).use { listener ->
            listener.needClientAuth = true
            listener.enabledProtocols = arrayOf("TLSv1.2")
            val result = FutureTask {
                (listener.accept() as SSLSocket).use {
                    it.soTimeout = 5000
                    it.startHandshake()
                    it.session.peerCertificates.first()
                }
            }
            Thread(result).apply { isDaemon=true; start() }
            (clientTls.sslSocketFactory().createSocket(host,listener.localPort) as SSLSocket).use {
                it.soTimeout = 5000
                it.startHandshake()
                assertEquals(server.certificate,it.session.peerCertificates.first())
                assertEquals(client.certificate,result.get(6,TimeUnit.SECONDS))
            }
        }
    }
}
