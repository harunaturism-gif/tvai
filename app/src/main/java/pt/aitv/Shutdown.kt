package pt.aitv

import android.app.*
import android.content.*
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.DateFormat
import java.util.Date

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
    fun schedule(tv: Tv, minutes: Int): String = synchronized(lock) {
        require(minutes in 1..1440)
        val old = read()
        if (old.at != 0L && targetId() != tv.pin) return "Cancele primeiro o temporizador de ${old.name}."
        val at = System.currentTimeMillis() + minutes * 60000L
        val reply = Bridge.call(tv,"timer",arg=at.toString())
        val remote = reply?.optBoolean("ok") == true
        if (!remote && old.onTv && old.at > 0) return "Não consegui alterar o temporizador na TV."
        // A companion confirmation transfers execution to the TV. The local
        // wakeup only retires the displayed entry in that case.
        val localExact = arm(at,at)
        val exact = if (remote) reply!!.optBoolean("exact") else localExact
        prefs.edit().clear().putLong("at",at).putString("id",tv.pin)
            .putBoolean("remote",remote).putBoolean("exact",exact).commit()
        val label = if (remote) "na TV" else "no telemóvel"
        "Programado $label para ${read().time}" + if (exact) "." else " (hora aproximada)."
    }
    fun cancel(): String = synchronized(lock) {
        val t = read()
        if (t.at == 0L) return "Sem temporizador ativo."
        if (t.onTv) {
            val tv = vault.devices().find { it.pin == targetId() }
            if (tv == null || Bridge.call(tv,"cancel")?.optBoolean("ok") != true)
                return "Não consegui confirmar o cancelamento. Verifique o complemento na TV."
        }
        alarms.cancel(intent(t.at))
        prefs.edit().clear().commit()
        "Temporizador cancelado."
    }
    fun restore() = synchronized(lock) {
        val t = read()
        if (t.at != 0L) {
            val exact = arm(maxOf(t.at,System.currentTimeMillis()+1000),t.at)
            if (!t.onTv) prefs.edit().putBoolean("exact",exact).apply()
        }
    }
    private fun finish(note: String) { prefs.edit().clear().putString("note",note).commit() }
    suspend fun fire(expected: Long) {
        val t = read()
        if (expected == 0L || expected != t.at) return
        val tv = vault.devices().find { it.pin == targetId() }
        if (t.onTv || tv == null || System.currentTimeMillis() - expected > 900000L) {
            synchronized(lock) { if (read().at == expected) finish(if (t.onTv) "Prazo na TV terminado. Estado por confirmar." else "Prazo expirado sem ligação à TV.") }
            return
        }
        var result: String? = null
        try {
            Session(tv).use { s ->
                s.open()
                if (s.state.on == false) result = "A TV indicou estar desligada."
                else {
                    synchronized(lock) {
                        if (read().at != expected) return
                        s.remote.key(Button.OFF.code)
                        result = "Pedido de suspensão enviado. Sem confirmação."
                    }
                    delay(450)
                    if (s.state.on == false) result = "A TV confirmou a suspensão."
                }
            }
        } catch (_: Exception) { /* retry below */ }
        synchronized(lock) {
            if (read().at != expected) return
            val tries = prefs.getInt("tries",0)
            if (result != null) finish(result!!)
            else if (tries < 2) {
                arm(System.currentTimeMillis() + (tries+1)*90000L,expected)
                prefs.edit().putInt("tries",tries+1).putString("note","Sem ligação. Vou tentar novamente.").commit()
            } else finish("Não consegui contactar a TV para a desligar.")
        }
    }
    companion object { private val lock = Any() }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val wake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"aitv:timer")
        wake.acquire(15000)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val manager = Shutdown(context)
                if (intent.action != null) manager.restore() else manager.fire(intent.getLongExtra("at",0))
            } finally { if (wake.isHeld) wake.release(); pending.finish() }
        }
    }
}
