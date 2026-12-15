package pt.aitv

import kotlinx.coroutines.*
import kotlin.math.*

internal class Executor(
    private val tv: Tv?,
    private val link: TvLink,
    private val alarm: Shutdown,
    private val scan: suspend () -> Int,
    private val confirm: suspend () -> Boolean,
    var app: Streaming?,
    var title: String,
    var picks: Picks = Picks()
) {
    var sentPlayback = false
        private set
    private var unreachable = false
    private var wakeSent = false
    private suspend fun session(): ActiveTv? {
        if (unreachable || tv == null) return null
        return try { link.connect(tv) } catch (e: CancellationException) { throw e }
        catch (_: Exception) { unreachable = true; null }
    }
    private suspend fun awaitState(timeout: Long, check: (TvState) -> Boolean): Boolean {
        return withTimeoutOrNull(timeout) {
            while (!check(link.live.value)) delay(60)
            true
        } == true
    }
    private suspend fun press(s: ActiveTv?, k: Button): String {
        if (k == Button.OK && !confirm()) return "Seleção cancelada."
        if (s == null) return unavailable()
        if (k == Button.OFF) return Power.off(s)
        if (k == Button.ON && s.state.on == true) return "A TV já indica estar ligada."
        val before = s.state
        s.remote.key(k.code)
        if (k == Button.PLAY) sentPlayback = true
        if (k == Button.ON && awaitState(1500) { it.on == true }) return "A TV confirmou que está ligada."
        if (k == Button.MUTE && awaitState(700) { it.muted != null && it.muted != before.muted })
            return if (s.state.muted == true) "Som silenciado pela TV." else "Som ativado pela TV."
        if (k == Button.LOUDER || k == Button.SOFTER) {
            if (awaitState(400) { it.volume != null && it.volume != before.volume }) return "Volume indicado pela TV: ${s.state.volume}."
        }
        if (s.state.errorCount > before.errorCount) return "Erro comunicado pela TV."
        return "${k.label} · Tecla enviada, sem confirmação."
    }
    private fun unavailable() = if (tv == null) "Emparelhe uma TV para executar este pedido." else "Não consegui ligar a ${tv.name}."
    private suspend fun volume(s: ActiveTv?, n: Int, relative: Boolean): String {
        if (relative) require(n in -10..10) else require(n in 0..100)
        if (s == null) return unavailable()
        awaitState(650) { it.volume != null }
        val start = s.state.volume
        if (start == null) {
            if (!relative) return "A TV não indica o volume. Não ajustei às cegas."
            repeat(abs(n)) { s.remote.key(if (n < 0) 25 else 24); delay(130) }
            return "Volume · Ajuste enviado, nível desconhecido."
        }
        val max = s.state.max.takeIf { it > 0 } ?: 100
        val target = if (relative) (n+start).coerceIn(0,max) else n
        if (target > max) return "A TV só permite valores até $max."
        var current: Int = start
        var sent = 0
        while (current != target && sent < 100) {
            currentCoroutineContext().ensureActive()
            val old = current
            if (sent > 0 && (target-start).toLong() * (target-current) < 0) break
            s.remote.key(if (target < current) 25 else 24)
            sent++
            if (!awaitState(750) { it.volume != null && it.volume != old }) break
            current = s.state.volume ?: break
            delay(65)
        }
        return if (s.state.volume == target) "Volume $target confirmado pela TV."
        else "Volume pedido: $target. Última leitura: $current. Ajuste interrompido."
    }
    private suspend fun launch(s: ActiveTv?, target: Streaming): String {
        if (tv == null) return unavailable()
        app = target
        val label = target.label
        if (s?.state?.app == target.pkg) return "$label já está em primeiro plano."
        val sent = s != null && runCatching { s.remote.launch(target.url) }.isSuccess
        if (sent && awaitState(2400) { it.app == target.pkg }) return "$label em primeiro plano."
        return if (sent) "$label · Abertura pedida, por confirmar." else "Não consegui abrir $label."
    }
    private suspend fun precise(s: ActiveTv?, ep: Episode, alternate: Boolean): String {
        if (s == null) return unavailable()
        title = ep.key
        app = Streaming.NETFLIX
        val errors = s.state.errorCount
        if (s.state.features and 512 == 0) return "A TV não aceita ligações diretas para episódios."
        s.remote.launch(ep.url(alternate))
        sentPlayback = true
        delay(1200)
        if (!alternate && s.state.ready && s.state.errorCount > errors) {
            currentCoroutineContext().ensureActive()
            s.remote.launch(ep.url(true))
            delay(700)
        }
        // A generic PLAY on the series page might resume another episode.
        val foreground = if (s.state.app == Streaming.NETFLIX.pkg) " Netflix em primeiro plano." else ""
        return "Enviei a ligação do episódio ${ep.number}.$foreground Reprodução por confirmar."
    }

    private suspend fun content(s: ActiveTv?, q: String, play: Boolean): String {
        if (tv == null) return unavailable()
        require(q.length in 1..160 && !Planner.sensitive(q))
        val target = app ?: Streaming.entries.find { it.pkg == s?.state?.app } ?: Streaming.YOUTUBE
        app = target
        title = q
        if (play && target == Streaming.NETFLIX) Catalogue.episode(q)?.let { return precise(s,it,false) }
        val direct = when {
            !play -> null
            target == Streaming.NETFLIX -> picks.directLink(q) ?: target.title(q)
            else -> target.title(q)
        }
        val errors = s?.state?.errorCount
        var directSent = direct != null && s != null && runCatching { s.remote.launch(direct) }.isSuccess
        if (directSent) {
            sentPlayback = true
            delay(2100)
            if (s?.state?.errorCount != errors) directSent = false
        }
        var searched = false
        if (!directSent) {
            if (!searched && s != null) {
                val url = target.search(q)
                searched = url != null && runCatching { s.remote.launch(url) }.isSuccess
                if (!searched) {
                    s.remote.key(Button.SEARCH.code)
                    delay(1000)
                    if (s.remote.keyboard) {
                        s.remote.type(q)
                        delay(300)
                        s.remote.key(66)
                        searched = true
                    }
                }
            }
            if (!searched) return "Pesquisa de «$q» indisponível nesta interface."
            if (!play) return "Pesquisa de «$q» enviada a ${target.label}. Resultados por confirmar."
            sentPlayback = true
            delay(1500)
        }
        currentCoroutineContext().ensureActive()
        if (directSent) {
            if (s?.state?.app == target.pkg && target != Streaming.SPOTIFY) s.remote.key(Button.PLAY.code)
            return "«$q» · Pedido de abertura enviado. Reprodução por confirmar."
        }
        return "Pesquisa de «$q» enviada. Sem resultado exato confirmado para iniciar a reprodução."
    }

    suspend fun run(a: Action): String {
        val n = a.arg.toIntOrNull()
        when (a.op) {
            "discover_tv" -> return "TVs detetadas na rede: ${scan()}."
            "schedule_shutdown" -> return tv?.let { alarm.schedule(it,requireNotNull(n)) } ?: unavailable()
            "cancel_shutdown" -> return alarm.cancel()
        }
        val s = session()
        if (s?.state?.on == false && !wakeSent && a.op in setOf("launch_app","open_content","search_content","play")) {
            wakeSent = true
            press(s,Button.ON)
            delay(600)
        }
        return when (a.op) {
            "retry_episode" -> precise(s,requireNotNull(Catalogue.episode(a.arg)),true)
            "connect_tv" -> if (s != null) "Ligação autenticada a ${s.tv.name}." else unavailable()
            "power_on" -> press(s,Button.ON)
            "power_off" -> press(s,Button.OFF)
            "play" -> press(s,Button.PLAY)
            "pause" -> press(s,Button.PAUSE)
            "mute","unmute" -> {
                val desired = a.op == "mute"
                if (s?.state?.muted == desired) (if (desired) "O som já está silenciado." else "O som já está ativo.")
                else press(s,Button.MUTE)
            }
            "navigate","press_key" -> press(s,Button.valueOf(a.arg.uppercase()))
            "launch_app" -> launch(s,requireNotNull(Streaming.find(a.arg)))
            "close_app" -> { val r = press(s,Button.HOME); "$r A aplicação pode continuar em segundo plano." }
            "search_content","open_content" -> content(s,a.arg,a.op == "open_content")
            "ime_delete","ime_enter" -> if (s?.remote?.keyboard != true) "Sem campo de texto confirmado." else {
                s.remote.key(if (a.op == "ime_delete") 67 else 66)
                "Tecla enviada. Resultado por confirmar."
            }
            "input_text" -> {
                if (s?.remote?.keyboard != true || Planner.sensitive(a.arg)) "Sem campo de texto confirmado."
                else { s.remote.type(a.arg); "Texto enviado para o teclado da TV." }
            }
            "adjust_volume","set_volume" -> volume(s,requireNotNull(n),a.op == "adjust_volume")
            "get_volume" -> s?.state?.volume?.let { "Volume indicado pela TV: $it." } ?: "Volume indisponível."
            "get_screen_state","verify_action" -> {
                if (s == null) return unavailable()
                val pack = s.state.app
                val foreground = Streaming.entries.find { it.pkg == pack }?.label ?: "desconhecida"
                val power = when(s?.state?.on) { true -> "ligada"; false -> "desligada"; null -> "sem indicação de energia" }
                "TV $power · App: $foreground · Volume: ${s?.state?.volume ?: "—"}."
            }
            else -> "Ferramenta indisponível."
        }
    }
}
