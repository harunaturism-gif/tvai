package pt.aitv

import android.content.Context
import android.os.Build
import java.util.concurrent.TimeUnit

internal enum class Outcome(val label:String) {
    VERIFIED("verificado"), SENT("enviado sem confirmação"), UNAVAILABLE("indisponível"), FAILED("falha"), INFO("informação")
}
internal fun outcome(result:String):Outcome {
    val r=plain(result)
    return when {
        "falha" in r || "nao consegui" in r || "erro" in r || "recus" in r -> Outcome.FAILED
        "enviad" in r || "pedida" in r || "por confirmar" in r -> Outcome.SENT
        "indisponivel" in r || "nao consigo" in r || "emparelhe" in r || "sem campo" in r || "nao aceita" in r -> Outcome.UNAVAILABLE
        "confirmou" in r || "confirmado pela tv" in r || "em primeiro plano" in r || "programado" in r ||
            "cancelado." in r || "indica estar" in r || "volume indicado" in r -> Outcome.VERIFIED
        else -> Outcome.INFO
    }
}
internal class Diagnostics(context:Context) {
    private val prefs=context.getSharedPreferences("trace5",Context.MODE_PRIVATE)
    fun event(action:String,start:Long,engine:String,result:String,error:Throwable?=null) {
        val op=action.takeIf { it in operations || it in setOf("clock_shutdown","turn","alarm","ime_enter","ime_delete","retry_episode","connect","cast","catalog","api") } ?: "other"
        val ms=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)
        val provider=engine.takeIf { name -> Provider.entries.any { it.label==name } || name in listOf("Nano","Qwen3 · 0.6B",tr(R.string.ai_title),tr(R.string.native_engine),tr(R.string.msg_catalogo_9),"Wi-Fi") }?:"Local"
        val issue=error?.javaClass?.simpleName ?: Regex("""HTTP \d{3}""").find(result)?.value.orEmpty()
        val status=if(error!=null) Outcome.FAILED else outcome(result)
        synchronized(Diagnostics::class.java) {
            val row=System.currentTimeMillis().toString()+" "+op+" "+ms+" ms "+provider+" "+status.label+" "+issue
            prefs.edit().putString("events",(prefs.getString("events","").orEmpty().lines()+row).takeLast(120).joinToString("\n")).apply()
        }
    }
    fun report(s:TvState,timer:Timer,engine:String)=buildString {
        appendLine("TVAI 0.6-beta / Android "+Build.VERSION.RELEASE+" / "+Build.MANUFACTURER+" "+Build.MODEL)
        appendLine("Wi-Fi · Android TV Remote v2 · TLS · sessão="+s.ready+" · energia="+s.on+" · erros="+s.errorCount)
        appendLine("Temporizador ativo="+(timer.at>0)+" · exato="+timer.exact+" · motor="+engine)
        appendLine("UTC(ms) operação tempo motor resultado erro")
        append(prefs.getString("events",""))
    }
}
