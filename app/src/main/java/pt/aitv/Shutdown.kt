package pt.aitv

import android.app.*
import android.content.*
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.DateFormat
import java.util.Date
import java.time.ZonedDateTime
import java.time.LocalTime

internal object ClockAlarm {
    private val pattern=Regex("""(?:deslig(?:a|ue|ar)(?: a (?:tv|televisao))? as|turn off(?: the tv)? at|apaga la tv a las|eteins la (?:tv|tele) a|(?:fernseher|tv) um|выключи телевизор в) ([01]?[0-9]|2[0-3]):([0-5][0-9])(?: uhr)?(?: ausschalten)?[.!]?""")
    fun time(input:String):String? {
        val match=pattern.matchEntire(plain(input.trim())) ?: return null
        if(" um " in match.value && "ausschalten" !in match.value)return null
        return match.groupValues[1].padStart(2,'0')+":"+match.groupValues[2]
    }
    fun next(value:String,now:ZonedDateTime=ZonedDateTime.now()):Long {
        val requested=LocalTime.parse(value)
        val day=if(requested.isAfter(now.toLocalTime()))now.toLocalDate() else now.toLocalDate().plusDays(1)
        return day.atTime(requested).atZone(now.zone).toInstant().toEpochMilli()
    }
}

data class Timer(val at: Long, val name: String, val onTv: Boolean, val exact: Boolean, val note: String) {
    val time: String get() = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
}

class Shutdown(private val context: Context) {
    private val prefs = context.getSharedPreferences("alarm",Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val vault = Vault(context)
    val precise get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
    private fun intent(at: Long) = PendingIntent.getBroadcast(context,1,
        Intent(context,AlarmReceiver::class.java).putExtra("at",at),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun read(): Timer {
        val pin = prefs.getString("id","")
        return Timer(prefs.getLong("at",0),vault.devices().find { it.pin == pin }?.name.orEmpty(),
            prefs.getBoolean("remote",false),prefs.getBoolean("exact",false),prefs.getString("note","").orEmpty())
    }
    fun targetId() = prefs.getString("id","")
    private fun arm(whenMs: Long, id: Long): Boolean {
        val token = intent(id)
        if (precise) try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,whenMs,token)
            return true
        } catch (_: SecurityException) { }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,whenMs,token)
        return false
    }
    fun schedule(tv: Tv, minutes: Int): String {
        require(minutes in 1..1440)
        return scheduleAt(tv,System.currentTimeMillis()+minutes*60000L)
    }
    fun scheduleAt(tv:Tv,at:Long):String = synchronized(lock) {
        require(at-System.currentTimeMillis() in 1L..26*3600000L)
        val old = read()
        if (old.at != 0L && targetId() != tv.pin) return tr(R.string.msg_cancele_primeiro_o_temporizador_de_o_535, old.name)
        if (old.onTv && old.at > 0) return tr(R.string.msg_existe_um_alarme_anterior_na_tv_veri_536)
        val exact = arm(at,at)
        check(prefs.edit().clear().putLong("at",at).putString("id",tv.pin).putBoolean("exact",exact).commit())
        tr(R.string.msg_programado_no_telemovel_para_read_ti_537, read().time) + if (exact) "." else tr(R.string.msg_hora_aproximada_538)
    }
    fun cancel(): String = synchronized(lock) {
        val t = read()
        if (t.at == 0L) return tr(R.string.msg_sem_temporizador_ativo_539)
        if (t.onTv) return tr(R.string.msg_este_alarme_antigo_foi_guardado_na_t_540)
        alarms.cancel(intent(t.at))
        prefs.edit().clear().commit()
        tr(R.string.msg_temporizador_cancelado_541)
    }
    fun restore() = synchronized(lock) {
        val t = read()
        if (t.at != 0L) {
            val exact = arm(maxOf(t.at,System.currentTimeMillis()+1000),t.at)
            if (!t.onTv) prefs.edit().putBoolean("exact",exact).apply()
        }
    }
    private fun finish(note: String) { alarms.cancel(intent(0)); prefs.edit().clear().putString("note",note).commit() }
    suspend fun fire(expected: Long) = deliver(expected, vault.devices()) { target,guard ->
        Session(target).use { session ->
            session.open()
            Power.off(session,guard)
        }
    }
    internal suspend fun deliver(expected:Long,devices:List<Tv>,off:suspend (Tv, (()->Unit)->Boolean)->String) {
        val t = read()
        if (expected == 0L || expected != t.at) return
        val tv = devices.find { it.pin == targetId() }
        if (prefs.getBoolean("sent",false) || t.onTv || tv == null || System.currentTimeMillis() - expected > 900000L) {
            synchronized(lock) { if (read().at == expected) finish(if (t.onTv) tr(R.string.msg_prazo_na_tv_terminado_estado_por_con_542) else tr(R.string.msg_prazo_expirado_sem_ligacao_a_tv_543)) }
            return
        }
        synchronized(lock) {
            if (read().at != expected) return
            // Watchdog for process death while TLS is in progress.
            arm(System.currentTimeMillis()+120000L,expected)
        }
        var result: String? = null
        try {
            result = off(tv) { send ->
                synchronized(lock) {
                    if (read().at != expected || prefs.getBoolean("sent",false)) false
                    else {
                        check(prefs.edit().putBoolean("sent",true).commit())
                        send()
                        true
                    }
                }
            }
        } catch(e:CancellationException) { throw e }
        catch (_: Exception) { /* retry below */ }
        synchronized(lock) {
            if (read().at != expected) return
            val tries = prefs.getInt("tries",0)
            if (result != null) finish(result)
            else if (tries < 2) {
                arm(System.currentTimeMillis() + (tries+1)*90000L,expected)
                prefs.edit().putInt("tries",tries+1).putString("note",tr(R.string.msg_sem_ligacao_vou_tentar_novamente_544)).commit()
            } else finish(tr(R.string.msg_nao_consegui_contactar_a_tv_para_a_d_545))
        }
    }
    companion object { private val lock = Any() }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val wake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"aitv:timer")
        runCatching { wake.acquire(26000) }
        CoroutineScope(Dispatchers.IO).launch {
            val start=System.nanoTime()
            try {
                val manager = Shutdown(context)
                if (intent.action != null) manager.restore() else manager.fire(intent.getLongExtra("at",0))
                if(intent.action==null) Diagnostics(context).event("alarm",start,"Wi-Fi",manager.read().note)
            } catch(e:Exception) {
                Diagnostics(context).event("alarm",start,"Wi-Fi","",e)
            } finally { if (wake.isHeld) wake.release(); pending.finish() }
        }
    }
}
