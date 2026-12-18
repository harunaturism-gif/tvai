package pt.aitv

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.*
import com.google.ai.edge.litertlm.*
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request

internal object QwenFile {
    const val bytes=347251840L
    const val sha="2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139"
    const val url="https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/01d8620f3233a158edc2aa2c84f5d5e3fa0c02c0/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm"

    suspend fun install(source:InputStream,target:File,length:Long=bytes,hash:String=sha,progress:(Int)->Unit) {
        val temp=File(target.parentFile,target.name+".partial")
        val digest=MessageDigest.getInstance("SHA-256")
        var count=0L
        var pct=-1
        try {
            temp.outputStream().use { out ->
                val buffer=ByteArray(65536)
                while(true) {
                    currentCoroutineContext().ensureActive()
                    val n=source.read(buffer)
                    if(n<0)break
                    count+=n
                    require(count<=length)
                    digest.update(buffer,0,n)
                    out.write(buffer,0,n)
                    val value=(count*100/length).toInt()
                    if(value!=pct){pct=value;progress(value)}
                }
                out.fd.sync()
            }
            require(count==length && hex(digest)==hash)
            currentCoroutineContext().ensureActive()
            check(temp.renameTo(target))
        } finally { temp.delete() }
    }
    fun hex(digest:MessageDigest)=digest.digest().joinToString(""){ "%02x".format(it) }
}

internal class Qwen(context:Context) {
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("offline_llm",0)
    private val file=File(app.noBackupFilesDir,"qwen-0.6b-"+QwenFile.sha+".litertlm")
    private val cache=File(app.cacheDir,"qwen61")
    private val memory=app.getSystemService(ActivityManager::class.java)
    private fun info()=ActivityManager.MemoryInfo().also { memory.getMemoryInfo(it) }
    val compatible=Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() && android.os.Process.is64Bit() &&
        !memory.isLowRamDevice && info().totalMem>=2800L*1048576
    var installed by mutableStateOf(file.length()==QwenFile.bytes)
        private set
    var enabled by mutableStateOf(prefs.getBoolean("enabled",true))
        private set
    val selected get()=compatible && installed && enabled
    var progress by mutableIntStateOf(-1)
        private set
    var error by mutableIntStateOf(0)
        private set
    var running by mutableStateOf(false)
        private set
    private var verified=false
    private var download:Job?=null
    private val lock=Mutex()

    fun enable(on:Boolean) {
        prefs.edit().putBoolean("enabled",on).apply()
        enabled=on
    }
    fun start(scope:CoroutineScope) {
        if(!compatible || installed || download?.isActive==true)return
        error=0
        if(app.noBackupFilesDir.usableSpace<900000000L){error=R.string.q_space;return}
        progress=0
        download=scope.launch(Dispatchers.IO) {
            try {
                lock.withLock {
                    val http=OkHttpClient.Builder().followSslRedirects(false)
                        .readTimeout(45,TimeUnit.SECONDS).callTimeout(30,TimeUnit.MINUTES).build()
                    val call=http.newCall(Request.Builder().url(QwenFile.url).build())
                    // The request does not use a provider key, conversation or device identity.
                    val watcher=launch(start=CoroutineStart.UNDISPATCHED) {
                        try {awaitCancellation()} finally {call.cancel()}
                    }
                    try {
                        call.execute().use { response ->
                            check(response.code==200 && response.request.isHttps)
                            val body=checkNotNull(response.body)
                            check(body.contentLength() in listOf(-1L,QwenFile.bytes))
                            QwenFile.install(body.byteStream(),file){progress=it}
                        }
                        verified=true
                        enable(true)
                        installed=true
                    } finally {watcher.cancel()}
                }
            } catch(e:CancellationException){throw e}
              catch(_:Exception){if(isActive)error=R.string.q_failed}
            finally {progress=-1}
        }
    }
    fun stop(){download?.cancel()}
    fun remove(scope:CoroutineScope) {
        if(running || progress>=0)return
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                if(file.delete() || !file.exists()){
                    cache.deleteRecursively()
                    verified=false;installed=false;error=0
                } else error=R.string.q_failed
            }
        }
    }

    // One engine per request releases the native memory when the request finishes.
    suspend fun answer(prompt:String,partial:(String)->Unit):String = withContext(Dispatchers.IO) {
        lock.withLock {
            if(!selected)return@withLock ""
            running=true
            error=0
            try {
                val ram=info()
                if(ram.lowMemory || ram.availMem<700L*1048576) {
                    error=R.string.q_lowram
                    return@withLock ""
                }
                if(!verified) {
                    val hash=MessageDigest.getInstance("SHA-256")
                    file.inputStream().use { input ->
                        val buffer=ByteArray(65536)
                        while(true) {
                            ensureActive()
                            val n=input.read(buffer)
                            if(n<0)break
                            hash.update(buffer,0,n)
                        }
                    }
                    check(QwenFile.hex(hash)==QwenFile.sha)
                    verified=true
                }
                val result=withTimeoutOrNull(90000) {
                    cache.mkdirs()
                    val config=EngineConfig(modelPath=file.path,backend=Backend.CPU(2),maxNumTokens=1280,cacheDir=cache.path)
                    Engine(config).use { engine ->
                        engine.initialize()
                        ensureActive()
                        engine.createConversation(ConversationConfig()).use { chat ->
                            val text=StringBuilder()
                            try {
                                chat.sendMessageAsync(prompt.take(1500)).collect { chunk ->
                                    text.append(chunk.toString())
                                    if(text.length>2400)throw IllegalStateException()
                                    partial(text.toString())
                                }
                            } catch(e:Exception) {
                                runCatching {chat.cancelProcess()}
                                throw e
                            }
                            text.toString().trim()
                        }
                    }
                }.orEmpty()
                if(result.isBlank())error=R.string.q_error
                result
            } catch(e:CancellationException){throw e}
              catch(_:LinkageError){error=R.string.q_error;""}
              catch(_:Exception){error=R.string.q_error;""}
            finally {running=false}
        }
    }
}
