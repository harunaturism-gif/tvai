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
        if (k == Button.OK && !confirm()) return tr(R.string.msg_selecao_cancelada_333)
        if (s == null) return unavailable()
        if (k == Button.OFF) return Power.off(s)
        if (k == Button.ON && s.state.on == true) return tr(R.string.msg_a_tv_ja_indica_estar_ligada_334)
        val before = s.state
        s.remote.key(k.code)
        if (k == Button.PLAY) sentPlayback = true
        if (k == Button.ON && awaitState(1500) { it.on == true }) return tr(R.string.msg_a_tv_confirmou_que_esta_ligada_335)
        if (k == Button.MUTE && awaitState(700) { it.muted != null && it.muted != before.muted })
            return if (s.state.muted == true) tr(R.string.msg_som_silenciado_pela_tv_336) else tr(R.string.msg_som_ativado_pela_tv_337)
        if (k == Button.LOUDER || k == Button.SOFTER) {
            if (awaitState(400) { it.volume != null && it.volume != before.volume }) return tr(R.string.msg_volume_indicado_pela_tv_s_state_volu_338, s.state.volume)
        }
        if (s.state.errorCount > before.errorCount) return tr(R.string.msg_erro_comunicado_pela_tv_339)
        return tr(R.string.msg_k_label_tecla_enviada_sem_confirmaca_340, k.label)
    }
    private fun unavailable() = if (tv == null) tr(R.string.msg_emparelhe_uma_tv_para_executar_este_341) else tr(R.string.msg_nao_consegui_ligar_a_tv_name_342, tv.name)
    private suspend fun volume(s: ActiveTv?, n: Int, relative: Boolean): String {
        if (relative) require(n in -10..10) else require(n in 0..100)
        if (s == null) return unavailable()
        awaitState(650) { it.volume != null }
        val start = s.state.volume
        if (start == null) {
            if (!relative) return tr(R.string.msg_a_tv_nao_indica_o_volume_nao_ajustei_343)
            repeat(abs(n)) { s.remote.key(if (n < 0) 25 else 24); delay(130) }
            return tr(R.string.msg_volume_ajuste_enviado_nivel_desconhe_344)
        }
        val max = s.state.max.takeIf { it > 0 } ?: 100
        val target = if (relative) (n+start).coerceIn(0,max) else n
        if (target > max) return tr(R.string.msg_a_tv_so_permite_valores_ate_max_345, max)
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
        return if (s.state.volume == target) tr(R.string.msg_volume_target_confirmado_pela_tv_346, target)
        else tr(R.string.msg_volume_pedido_target_ultima_leitura_347, target, current)
    }
    private suspend fun launch(s: ActiveTv?, target: Streaming): String {
        if (tv == null) return unavailable()
        app = target
        val label = target.label
        if (s?.state?.app == target.pkg) return tr(R.string.msg_label_ja_esta_em_primeiro_plano_348, label)
        val sent = s != null && runCatching { s.remote.launch(target.url) }.isSuccess
        if (sent && awaitState(2400) { it.app == target.pkg }) return tr(R.string.msg_label_em_primeiro_plano_349, label)
        return if (sent) tr(R.string.msg_label_abertura_pedida_por_confirmar_350, label) else tr(R.string.msg_nao_consegui_abrir_label_351, label)
    }
    private suspend fun precise(s: ActiveTv?, ep: Episode, alternate: Boolean): String {
        if (s == null) return unavailable()
        title = ep.key
        app = Streaming.NETFLIX
        val errors = s.state.errorCount
        if (s.state.features and 512 == 0) return tr(R.string.msg_a_tv_nao_aceita_ligacoes_diretas_par_352)
        s.remote.launch(ep.url(alternate))
        sentPlayback = true
        delay(1200)
        if (!alternate && s.state.ready && s.state.errorCount > errors) {
            currentCoroutineContext().ensureActive()
            s.remote.launch(ep.url(true))
            delay(700)
        }
        // A generic PLAY on the series page might resume another episode.
        val foreground = if (s.state.app == Streaming.NETFLIX.pkg) tr(R.string.msg_netflix_em_primeiro_plano_353) else ""
        return tr(R.string.msg_enviei_a_ligacao_do_episodio_ep_numb_354, ep.number, foreground)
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
            if (!searched) return tr(R.string.msg_pesquisa_de_q_indisponivel_nesta_int_355, q)
            if (!play) return tr(R.string.msg_pesquisa_de_q_enviada_a_target_label_356, q, target.label)
            sentPlayback = true
            delay(1500)
        }
        currentCoroutineContext().ensureActive()
        if (directSent) {
            if (s?.state?.app == target.pkg && target != Streaming.SPOTIFY) s.remote.key(Button.PLAY.code)
            return tr(R.string.msg_q_pedido_de_abertura_enviado_reprodu_357, q)
        }
        return tr(R.string.msg_pesquisa_de_q_enviada_sem_resultado_358, q)
    }

    suspend fun run(a: Action): String {
        val n = a.arg.toIntOrNull()
        when (a.op) {
            "discover_tv" -> return tr(R.string.msg_tvs_detetadas_na_rede_scan_359, scan())
            "clock_shutdown" -> return tv?.let {alarm.scheduleAt(it,ClockAlarm.next(a.arg))} ?: unavailable()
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
            "connect_tv" -> if (s != null) tr(R.string.msg_ligacao_autenticada_a_s_tv_name_360, s.tv.name) else unavailable()
            "power_on" -> press(s,Button.ON)
            "power_off" -> press(s,Button.OFF)
            "play" -> press(s,Button.PLAY)
            "pause" -> press(s,Button.PAUSE)
            "mute","unmute" -> {
                val desired = a.op == "mute"
                if (s?.state?.muted == desired) (if (desired) tr(R.string.msg_o_som_ja_esta_silenciado_361) else tr(R.string.msg_o_som_ja_esta_ativo_362))
                else press(s,Button.MUTE)
            }
            "navigate","press_key" -> press(s,Button.valueOf(a.arg.uppercase()))
            "launch_app" -> launch(s,requireNotNull(Streaming.find(a.arg)))
            "close_app" -> { val r = press(s,Button.HOME); tr(R.string.msg_r_a_aplicacao_pode_continuar_em_segu_363, r) }
            "search_content","open_content" -> content(s,a.arg,a.op == "open_content")
            "ime_delete","ime_enter" -> if (s?.remote?.keyboard != true) tr(R.string.msg_sem_campo_de_texto_confirmado_364) else {
                s.remote.key(if (a.op == "ime_delete") 67 else 66)
                tr(R.string.msg_tecla_enviada_resultado_por_confirma_365)
            }
            "input_text" -> {
                if (s?.remote?.keyboard != true || Planner.sensitive(a.arg)) tr(R.string.msg_sem_campo_de_texto_confirmado_364)
                else { s.remote.type(a.arg); tr(R.string.msg_texto_enviado_para_o_teclado_da_tv_366) }
            }
            "adjust_volume","set_volume" -> volume(s,requireNotNull(n),a.op == "adjust_volume")
            "get_volume" -> s?.state?.volume?.let { tr(R.string.msg_volume_indicado_pela_tv_it_367, it) } ?: tr(R.string.msg_volume_indisponivel_368)
            "get_screen_state","verify_action" -> {
                if (s == null) return unavailable()
                val pack = s.state.app
                val foreground = Streaming.entries.find { it.pkg == pack }?.label ?: tr(R.string.msg_desconhecida_696)
                val power = when(s?.state?.on) { true -> tr(R.string.msg_ligada_694); false -> tr(R.string.msg_desligada_695); null -> tr(R.string.msg_sem_indicacao_de_energia_369) }
                tr(R.string.msg_tv_power_app_foreground_volume_s_sta_370, power, foreground, s?.state?.volume ?: "—")
            }
            else -> tr(R.string.msg_ferramenta_indisponivel_371)
        }
    }
}
