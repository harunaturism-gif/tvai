package pt.aitv.tv

import android.app.*
import android.content.*
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import pt.aitv.*

class Setup : Activity() {
    private val secure by lazy { Vault(this) }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    override fun onResume() { super.onResume(); draw() }
    private fun draw() {
        val d = resources.displayMetrics.density
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val h = (d*46).toInt()
            setPadding(h,h/2,h,h/2)
            setBackgroundColor(Color.rgb(17,18,29))
        }
        fun label(line: String, size: Float, color: String = "#EAE8FF") {
            layout.addView(TextView(this).apply {
                text = line
                textSize = size
                setTextColor(Color.parseColor(color))
                setPadding(0,(6*d).toInt(),0,(6*d).toInt())
            })
        }
        fun action(line: String, block: () -> Unit) {
            layout.addView(Button(this).apply {
                text = line
                isAllCaps = false
                setOnClickListener { block() }
            })
        }
        fun settings(i: Intent) {
            runCatching { startActivity(i) }.onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        label("AI TV   /   Complemento",26f)
        label("Use apenas numa rede privada de confiança. A acessibilidade permite ler controlos, pesquisar e selecionar títulos nas quatro apps e bloquear o ecrã. Não são recolhidas imagens. Desative o serviço para revogar o acesso.",15f)
        val code = secure.get("access")
        if (code.isEmpty()) {
            action("Aceitar e gerar código privado") {
                secure.put("access",Bridge.newCode())
                draw()
            }
        } else {
            label("Na app do telemóvel, abra Televisões › Complemento e introduza este código.",15f)
            label(code.chunked(4).joinToString("  "),20f,"#BBABFF")
            label(if (Helper.active != null) "Serviço ativo  •  ${Helper.address}" else "Serviço inativo. Ative AI TV Companion em Acessibilidade.",16f,"#84E3CD")
            action("Abrir acessibilidade") { settings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            if (Build.VERSION.SDK_INT >= 31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms())
                action("Permitir alarmes exatos") { settings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName"))) }
            val alarm = Sleep.at(this)
            if (alarm > 0) action("Cancelar temporizador de ${java.text.DateFormat.getTimeInstance().format(java.util.Date(alarm))}") {
                Sleep.set(this,0L); draw()
            }
            action("Revogar código e desativar serviço") {
                secure.put("access","")
                Sleep.set(this,0L)
                Helper.active?.disableSelf()
                draw()
            }
        }
        setContentView(ScrollView(this).apply { addView(layout) })
    }
}

class Sleep : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val time = at(c)
        if (time == 0L) return
        val now = System.currentTimeMillis()
        if (time > now) { set(c,time); return }
        if (now-time < 900000L && Helper.active == null) {
            arm(c,now+60000)
            return
        }
        if (now-time < 900000L) Helper.active?.sleep()
        set(c,0)
    }
    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("alarm",Context.MODE_PRIVATE)
        fun at(c: Context) = prefs(c).getLong("time",0)
        fun set(c: Context, time: Long): Boolean {
            val exact = arm(c,time)
            check(prefs(c).edit().putLong("time",time).commit())
            return exact
        }
        private fun arm(c: Context,time: Long): Boolean {
            val a = c.getSystemService(AlarmManager::class.java)
            val token = PendingIntent.getBroadcast(c,0,Intent(c,Sleep::class.java),PendingIntent.FLAG_IMMUTABLE)
            if (time == 0L) { a.cancel(token); return false }
            if (Build.VERSION.SDK_INT < 31 || a.canScheduleExactAlarms()) try {
                a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,time,token)
                return true
            } catch (_: SecurityException) { }
            a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,time,token)
            return false
        }
    }
}
