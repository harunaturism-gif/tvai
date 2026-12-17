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

class TvApplication : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        Language.refresh(this)
        Identity.vault = Vault(this)
        Identity.networks = getSystemService(android.net.ConnectivityManager::class.java)
    }
}

internal object Identity {
    lateinit var vault: Vault
    // Supply Conscrypt with a standard PKCS#8 key, avoiding vendor-specific
    // external RSA callbacks. The private key is encrypted at rest by Vault.
    private val software by lazy {
        val name = "remote-client-rsa-2"
        val pem = vault.get(name).ifEmpty {
            val cert = ClientIdentity.create()
            (cert.certificatePem() + cert.privateKeyPkcs8Pem()).also { vault.put(name,it) }
        }
        ClientIdentity.restore(pem)
    }
    var networks: android.net.ConnectivityManager? = null
    @Suppress("DEPRECATION")
    private fun localSocket(ip: InetAddress): Socket {
        val cm = networks ?: error(tr(R.string.msg_wi_fi_indisponivel_489))
        val net = cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true &&
                cm.getLinkProperties(n)?.routes?.any { !it.isDefaultRoute && it.matches(ip) } == true
        }
        return net?.socketFactory?.createSocket() ?: error(tr(R.string.msg_tv_fora_da_rede_wi_fi_553))
    }
    private const val ALIAS = "aitv-remote-v2"
    val pair by lazy {
        val ks = store()
        if (!ks.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(ALIAS, PURPOSE_SIGN or PURPOSE_VERIFY)
                    .setCertificateSubject(X500Principal("CN=AI TV Assistant"))
                    .setCertificateNotAfter(Date(System.currentTimeMillis() + 315576000000L))
                    .setKeySize(2048).setDigests(DIGEST_SHA256,DIGEST_SHA384,DIGEST_SHA512,DIGEST_NONE)
                    .setSignaturePaddings(SIGNATURE_PADDING_RSA_PKCS1,SIGNATURE_PADDING_RSA_PSS).build())
            }.generateKeyPair()
        }
        ks.getEntry(ALIAS,null) as KeyStore.PrivateKeyEntry
    }
    private fun manager(pair: KeyStore.PrivateKeyEntry) = object : X509ExtendedKeyManager() {
        override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
        override fun chooseEngineClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = ALIAS
        override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
        override fun getCertificateChain(alias: String?) = arrayOf(pair.certificate as X509Certificate)
        override fun getPrivateKey(alias: String?) = pair.privateKey
        override fun getServerAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
    }
    fun fingerprint(c: java.security.cert.Certificate): String =
        b64(MessageDigest.getInstance("SHA-256").digest(c.publicKey.encoded))

    fun socket(tv: Tv, pairing: Boolean, stage: (String) -> Unit = {}): SSLSocket {
        val address = privateAddress(tv.host)
        check(pairing || tv.pin.isNotBlank())
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = throw CertificateException()
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
                // Initial trust is established by the on-screen Polo code. Every later
                // connection must present the very same public key, even after DHCP.
                if (chain.isEmpty() || (!pairing && fingerprint(chain[0]) != tv.pin))
                    throw CertificateException(tr(R.string.msg_identidade_da_tv_alterada_554))
            }
        }
        stage("Identidade Android Keystore")
        val key = if (pairing || tv.rsaV2) software else pair
        check(key.certificate.publicKey.algorithm == "RSA")
        val port = if (pairing) 6467 else tv.port
        for (legacy in listOf(true,false)) {
            stage("Wi-Fi TCP $port")
            val raw = localSocket(address)
            try {
                raw.connect(InetSocketAddress(address,port),5000)
                raw.tcpNoDelay = true
                raw.soTimeout = 10000
                stage("TLS $port")
                val tls = SSLContext.getInstance("TLS")
                tls.init(arrayOf(manager(key)),arrayOf(trust),SecureRandom())
                val secure = tls.socketFactory.createSocket(raw,tv.host,port,true) as SSLSocket
                if (legacy) secure.enabledProtocols = arrayOf("TLSv1.2")
                secure.soTimeout = 10000
                secure.startHandshake()
                return secure
            } catch (e: Exception) {
                runCatching { raw.close() }
                if (!legacy || e !is SSLException) throw e
            }
        }
        error("TLS")
    }
}
