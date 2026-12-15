package pt.aitv

import okhttp3.tls.HeldCertificate
import java.security.KeyStore
import java.util.concurrent.TimeUnit

internal object ClientIdentity {
    fun create() = HeldCertificate.Builder().rsa2048()
        .commonName("AI TV Assistant")
        .duration(3650,TimeUnit.DAYS).build()

    fun restore(pem: String): KeyStore.PrivateKeyEntry {
        val client = HeldCertificate.decode(pem)
        client.certificate.verify(client.keyPair.public)
        return KeyStore.PrivateKeyEntry(client.keyPair.private,arrayOf(client.certificate))
    }
}
