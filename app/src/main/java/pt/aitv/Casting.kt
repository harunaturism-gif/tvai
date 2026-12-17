package pt.aitv

import android.content.Context
import android.net.*
import android.os.SystemClock
import androidx.compose.runtime.*
import com.google.android.gms.cast.*
import com.google.android.gms.cast.framework.*
import kotlinx.coroutines.*
import java.io.*
import java.net.*
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore

class TvCastOptions : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setResumeSavedSession(false).setEnableReconnectionService(false).build()
    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

internal fun byteRange(header: String?, length: Long): LongRange? {
    if (length <= 0) return null
    if (header == null) return 0L until length
    val (a,b) = Regex("""bytes=(\d*)-(\d*)""").matchEntire(header.trim())?.destructured ?: return null
    val start = if (a.isEmpty()) (length-(b.toLongOrNull() ?: return null)).coerceAtLeast(0)
        else a.toLongOrNull() ?: return null
    val end = if (a.isEmpty() || b.isEmpty()) length-1 else (b.toLongOrNull() ?: return null).coerceAtMost(length-1)
    return if (start in 0..end) start..end else null
}

// A session serves one selected file on the Wi-Fi address only. The receiver
// needs HTTP byte ranges for seek. Neither file names nor directory listings are exposed.
internal class LocalMedia(ctx: Context, private val file: File, val mime: String): Closeable {
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    @Suppress("DEPRECATION")
    private val wifi = cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true }
        ?: error(tr(R.string.msg_wi_fi_indisponivel_489))
    private val address = cm.getLinkProperties(wifi)!!.linkAddresses.map { it.address }
        .first { it is Inet4Address && it.isSiteLocalAddress }
    private val path = "/"+UUID.randomUUID()
    private val server = ServerSocket(0,4,address)
    private val jobs = CoroutineScope(Dispatchers.IO+SupervisorJob())
    private val slots = Semaphore(4)
    val url get() = "http://"+address.hostAddress+":"+server.localPort+path
    init {
        jobs.launch {
            while (isActive) {
                val peer = try { server.accept() } catch (_: IOException) { break }
                if (!peer.inetAddress.isSiteLocalAddress || !slots.tryAcquire()) { peer.close(); continue }
                launch {
                    try { peer.use { serve(it) } } catch (_: IOException) { } finally { slots.release() }
                }
            }
        }
        jobs.launch { delay(3*60*60*1000L); close() }
    }
    private fun serve(peer: Socket) {
        peer.soTimeout = 8000
        val input = peer.getInputStream().buffered()
        val buf = StringBuilder()
        while (buf.length < 16384 && !buf.endsWith("\r\n\r\n")) {
            val ch = input.read()
            if (ch<0) return
            buf.append(ch.toChar())
        }
        val lines = buf.toString().lines()
        val verb = lines.first().substringBefore(' ')
        if (verb !in setOf("GET","HEAD","OPTIONS") || lines.first().split(" ").getOrNull(1)!=path) return
        val range = lines.firstOrNull { it.startsWith("Range:",true) }?.substringAfter(':')
        val bytes = byteRange(range,file.length())
        val out = peer.getOutputStream()
        fun write(s:String) = out.write(s.toByteArray())
        if (bytes==null) { write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */"+file.length()+"\r\n\r\n");return }
        write(if (range==null) "HTTP/1.1 200 OK\r\n" else "HTTP/1.1 206 Partial Content\r\n")
        write("Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: Range, Content-Type\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\nAccept-Ranges: bytes\r\nConnection: close\r\nContent-Type: $mime\r\n")
        if (range!=null) write("Content-Range: bytes "+bytes.first+"-"+bytes.last+"/"+file.length()+"\r\n")
        var remaining = bytes.last-bytes.first+1
        write("Content-Length: "+(if (verb=="OPTIONS") 0 else remaining)+"\r\n\r\n")
        if (verb!="GET") return
        RandomAccessFile(file,"r").use { stream ->
            stream.seek(bytes.first)
            val chunk = ByteArray(65536)
            while (!server.isClosed && remaining>0) {
                val n=stream.read(chunk,0,minOf(remaining,chunk.size.toLong()).toInt())
                if (n<0) return
                out.write(chunk,0,n)
                remaining-=n
            }
        }
    }
    override fun close() { server.close();jobs.cancel();file.delete() }
}

internal class Casting(private val context: Context) {
    var manager by mutableStateOf<SessionManager?>(null)
    var message by mutableStateOf(tr(R.string.msg_a_preparar_google_cast_500))
    var ready by mutableStateOf(false)
    var label by mutableStateOf("")
    private var serving: LocalMedia?=null
    private var closed=false
    private var started=false
    private val listener = object:SessionManagerListener<CastSession> {
        override fun onSessionStarted(s:CastSession,id:String) = connected(s)
        override fun onSessionResumed(s:CastSession,b:Boolean) = connected(s)
        override fun onSessionEnded(s:CastSession,e:Int) = ended()
        override fun onSessionStartFailed(s:CastSession,e:Int) = ended()
        override fun onSessionResumeFailed(s:CastSession,e:Int) = ended()
        override fun onSessionStarting(s:CastSession) { message=tr(R.string.msg_a_ligar_ao_recetor_501) }
        override fun onSessionResuming(s:CastSession,id:String) = Unit
        override fun onSessionEnding(s:CastSession) = Unit
        override fun onSessionSuspended(s:CastSession,e:Int) {ready=false;message=tr(R.string.msg_sessao_interrompida_502)}
    }
    private fun connected(s:CastSession) {
        ready=s.isConnected
        message=if (ready) tr(R.string.msg_ligado_a_503)+s.castDevice?.friendlyName else tr(R.string.msg_a_aguardar_o_recetor_504)
    }
    private fun ended() {
        ready=false
        serving?.close(); serving=null; label=""
        message=tr(R.string.msg_sem_sessao_selecione_um_recetor_cast_505)
    }
    fun init() {
        if (started || closed) return
        started=true
        val pool=Executors.newSingleThreadExecutor()
        runCatching {
            CastContext.getSharedInstance(context,pool).addOnCompleteListener { task ->
                pool.shutdown()
                if (!closed) {
                    if (task.isSuccessful) {
                        val sm=task.result.sessionManager
                        manager=sm
                        sm.addSessionManagerListener(listener,CastSession::class.java)
                        sm.currentCastSession?.let { connected(it) } ?: ended()
                    } else message=tr(R.string.msg_cast_indisponivel_verifique_os_servi_506)
                }
            }
        }.onFailure { pool.shutdown();message=tr(R.string.msg_google_cast_indisponivel_neste_dispo_507) }
    }
    suspend fun prepare(uri:Uri?, camera:android.graphics.Bitmap?=null) {
        if (!ready) return
        message=tr(R.string.msg_a_preparar_o_ficheiro_508)
        val file=runCatching { File.createTempFile("tvai-media-", ".tmp",context.cacheDir) }
            .getOrElse {message=tr(R.string.msg_sem_espaco_para_preparar_o_ficheiro_509);return}
        try {
            val media=withContext(Dispatchers.IO) {
                val mime = if (camera!=null) "image/jpeg" else context.contentResolver.getType(requireNotNull(uri)).orEmpty()
                require(mime.matches(Regex("(image|video|audio)/[a-zA-Z0-9._+-]+")))
                file.outputStream().use { out ->
                    if(camera!=null) check(camera.compress(android.graphics.Bitmap.CompressFormat.JPEG,93,out))
                    else context.contentResolver.openInputStream(requireNotNull(uri))!!.use { input ->
                        val block=ByteArray(65536)
                        while (true) {
                            ensureActive()
                            val n=input.read(block)
                            if(n<0) break
                            require(file.length()+n<=1073741824L)
                            out.write(block,0,n)
                        }
                    }
                }
                check(file.length()>0)
                LocalMedia(context,file,mime)
            }
            if (!ready || closed) { media.close(); return }
            serving?.close();serving=media
            label=media.mime
            message=tr(R.string.msg_ficheiro_pronto_toque_em_transmitir_510)
        } catch(e: Exception) {
            file.delete();message=tr(R.string.msg_nao_consegui_preparar_o_ficheiro_ver_511)
            if(e is CancellationException) throw e
        }
    }
    fun command(op:String) {
        val client=manager?.currentCastSession?.remoteMediaClient
        if (op=="end") { manager?.endCurrentSession(true); ended();return }
        if(client==null) { message=tr(R.string.msg_selecione_um_recetor_512);return }
        runCatching {
            when(op) {
                "play" -> client.play()
                "pause" -> client.pause()
                else -> {
                    val m=serving ?: return
                    val info=MediaInfo.Builder(m.url).setContentType(m.mime)
                        .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED).build()
                    client.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
                }
            }.setResultCallback { message=if (it.status.isSuccess) tr(R.string.msg_o_recetor_aceitou_o_pedido_513) else tr(R.string.msg_o_recetor_recusou_o_pedido_verifique_514) }
        }.onFailure { message=tr(R.string.msg_nao_consegui_enviar_o_pedido_515) }
    }
    fun close() { closed=true; manager?.removeSessionManagerListener(listener,CastSession::class.java);serving?.close() }
}
