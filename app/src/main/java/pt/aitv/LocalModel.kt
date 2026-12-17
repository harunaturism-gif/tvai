package pt.aitv

import android.os.Build
import com.google.mlkit.genai.common.*
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.*
import androidx.compose.runtime.*

internal class LocalModel {
    private val lazyClient = lazy { Generation.getClient() }
    private val client get()=lazyClient.value
    var state by mutableStateOf(tr(R.string.msg_a_verificar_compatibilidade_516))
    var ready by mutableStateOf(false)
    var downloadable by mutableStateOf(false)
    suspend fun probe() {
        val status=try {
            if(Build.VERSION.SDK_INT<31) FeatureStatus.UNAVAILABLE else withTimeoutOrNull(6000){ client.checkStatus() }
        } catch(e:CancellationException){throw e} catch(_:Exception){ null }
        ready=status==FeatureStatus.AVAILABLE
        downloadable=status==FeatureStatus.DOWNLOADABLE
        state=when(status) {
            FeatureStatus.AVAILABLE -> tr(R.string.msg_gemini_nano_disponivel_517)
            FeatureStatus.DOWNLOADABLE -> tr(R.string.msg_modelo_opcional_disponivel_para_tran_518)
            FeatureStatus.DOWNLOADING -> tr(R.string.msg_o_android_esta_a_transferir_o_modelo_519)
            else -> tr(R.string.msg_gemini_nano_indisponivel_o_motor_nat_520)
        }
    }
    suspend fun download() {
        if(!downloadable) return
        downloadable=false
        state=tr(R.string.msg_a_iniciar_transferencia_521)
        try {
            client.download().collect {
                if(it is DownloadStatus.DownloadProgress) state=tr(R.string.msg_transferidos_522)+it.totalBytesDownloaded/1048576+" MB"
            }
            probe()
        } catch(e:CancellationException){throw e}
        catch(_:Exception){state=tr(R.string.msg_falha_ao_transferir_o_modelo_524);downloadable=true}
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
