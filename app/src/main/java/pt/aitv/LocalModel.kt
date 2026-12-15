package pt.aitv

import android.os.Build
import com.google.mlkit.genai.common.*
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.*
import androidx.compose.runtime.*

internal class LocalModel {
    private val lazyClient = lazy { Generation.getClient() }
    private val client get()=lazyClient.value
    var state by mutableStateOf("A verificar compatibilidade…")
    var ready by mutableStateOf(false)
    var downloadable by mutableStateOf(false)
    suspend fun probe() {
        val status=try {
            if(Build.VERSION.SDK_INT<31) FeatureStatus.UNAVAILABLE else withTimeoutOrNull(6000){ client.checkStatus() }
        } catch(e:CancellationException){throw e} catch(_:Exception){ null }
        ready=status==FeatureStatus.AVAILABLE
        downloadable=status==FeatureStatus.DOWNLOADABLE
        state=when(status) {
            FeatureStatus.AVAILABLE -> "Gemini Nano disponível"
            FeatureStatus.DOWNLOADABLE -> "Modelo opcional disponível para transferir"
            FeatureStatus.DOWNLOADING -> "O Android está a transferir o modelo."
            else -> "Gemini Nano indisponível. O motor nativo continua ativo."
        }
    }
    suspend fun download() {
        if(!downloadable) return
        downloadable=false
        state="A iniciar transferência…"
        try {
            client.download().collect {
                if(it is DownloadStatus.DownloadProgress) state="Transferidos "+it.totalBytesDownloaded/1048576+" MB"
            }
            probe()
        } catch(e:CancellationException){throw e}
        catch(_:Exception){state="Falha ao transferir o modelo.";downloadable=true}
    }
    suspend fun answer(prompt:String,partial:(String)->Unit):String {
        if(!ready) return ""
        val out=StringBuilder()
        try {
            withTimeout(25000) {
                client.generateContentStream(prompt.take(5500)).collect {
                    out.append(it.candidates.firstOrNull()?.text.orEmpty())
                    if(out.length<3000) partial(out.toString())
                }
            }
        } catch(_:TimeoutCancellationException){ return "" }
          catch(e:CancellationException){throw e}
          catch(_:Exception){ return "" }
        return out.toString().take(3000).trim()
    }
    fun close(){ if(lazyClient.isInitialized()) runCatching { client.close() } }
}
