package pt.aitv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

class Pairing(val tv: Tv, private val stage: (String) -> Unit) : Closeable {
    private val socket = Identity.socket(tv, true, stage)
    private val stream = Framed(socket.inputStream,socket.outputStream)
    fun begin() = stream.requestPin(stage)
    fun finish(code: String): Tv {
        val peer = socket.session.peerCertificates.first()
        stream.confirm(pairingHash(socket.session.localCertificates.first().publicKey as RSAPublicKey,
            peer.publicKey as RSAPublicKey, code))
        return tv.copy(rsaV2 = true, pin = Identity.fingerprint(peer))
    }
    override fun close() { runCatching { socket.close() } }
}

internal interface ActiveTv {
    val tv: Tv
    val remote: RemoteV2
    val state: TvState
}
internal interface TvLink {
    val live: StateFlow<TvState>
    suspend fun connect(tv: Tv): ActiveTv
}
internal class Session(override val tv: Tv, private val changed: (TvState) -> Unit = {}) : Closeable, ActiveTv {
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var closed = false
    private val ready = CompletableDeferred<Boolean>()
    private lateinit var wire: Framed
    override val remote = RemoteV2 { wire.write(it) }
    override val state get() = if (closed) TvState() else remote.state

    suspend fun open() = withContext(Dispatchers.IO) {
        try {
            val ssl = Identity.socket(tv,false)
            socket = ssl
            check(!closed)
            ssl.soTimeout = 18000
            wire = Framed(ssl.inputStream,ssl.outputStream)
            // Closing the socket interrupts the blocking read on cancellation.
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    while (!closed) {
                        remote.receive(wire.read())
                        if (state.ready) ready.complete(true)
                        changed(state)
                    }
                } catch (_: Exception) {
                    ready.complete(false)
                } finally {
                    close()
                    changed(TvState())
                }
            }
            check(withTimeoutOrNull(4500) { ready.await() } == true && state.ready)
        } catch (e: Exception) { close(); throw e }
    }
    override fun close() {
        closed = true
        ready.complete(false)
        runCatching { socket?.close() }
    }
}

internal class Connection : Closeable, TvLink {
    override val live = MutableStateFlow(TvState())
    private val gate = Mutex()
    @Volatile private var active: Session? = null
    override suspend fun connect(tv: Tv): Session = gate.withLock {
        active?.let { if (it.tv == tv && it.state.ready) return@withLock it }
        close()
        lateinit var next: Session
        next = Session(tv) { if (active === next) live.value = it }
        active = next
        next.open()
        next
    }
    override fun close() {
        val old = active
        active = null
        live.value = TvState()
        old?.close()
    }
}

@Suppress("DEPRECATION")
class Discovery(context: Context, private val result: (Tv) -> Unit) : Closeable {
    private val manager = context.getSystemService(NsdManager::class.java)
    private val multicast = context.applicationContext.getSystemService(WifiManager::class.java)
        ?.createMulticastLock("ai-tv:nsd")
    private val waiting = ArrayDeque<NsdServiceInfo>()
    private var running = false
    private var resolving = false
    private val listener = object : NsdManager.DiscoveryListener {
        override fun onStartDiscoveryFailed(t: String, e: Int) = close()
        override fun onStopDiscoveryFailed(t: String, e: Int) = Unit
        override fun onDiscoveryStarted(t: String) = Unit
        override fun onDiscoveryStopped(t: String) = Unit
        override fun onServiceLost(s: NsdServiceInfo) = Unit
        override fun onServiceFound(s: NsdServiceInfo) { synchronized(this@Discovery) {
            if (waiting.size < 24) waiting.add(s)
            resolve()
        } }
    }
    @Synchronized fun start() {
        if (running) return
        running = true
        runCatching { multicast?.acquire() }
        runCatching { manager.discoverServices("_androidtvremote2._tcp.", NsdManager.PROTOCOL_DNS_SD,listener) }
            .onFailure { close() }
    }
    @Synchronized private fun resolve() {
        if (!running || resolving || waiting.isEmpty()) return
        resolving = true
        val s = waiting.removeFirst()
        runCatching {
            manager.resolveService(s,object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, e: Int) = next()
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress.orEmpty()
                    if (runCatching { privateAddress(host) }.isSuccess && info.port in 1..65535)
                        result(Tv(info.serviceName.take(60),host,port=info.port))
                    next()
                }
            })
        }.onFailure { next() }
    }
    @Synchronized private fun next() { resolving = false; resolve() }
    @Synchronized override fun close() {
        if (!running) return
        running = false
        waiting.clear()
        runCatching { manager.stopServiceDiscovery(listener) }
        runCatching { if (multicast?.isHeld == true) multicast.release() }
    }
}
