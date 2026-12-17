package pt.aitv

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * One user turn. Model output may select a title, never a URL. An episode
 * needs one verified catalogue entry before sending anything to the TV.
 */
internal class MediaTurn(
    val request: MediaRequest,
    initialApp: Streaming?,
    private val recent: List<Line>,
    private val picks: Picks,
    private val remember: (String) -> Unit,
    private val execute: suspend (Action) -> String
) {
    private var current = initialApp
    private var launched = false
    private var mediaResult: String? = null
    val known by lazy { request.exact() }
    val complete get() = mediaResult != null
    val lookupOnly get() = request.noPlayback || (request.wantsMovie && !request.startMovie)
    private suspend fun openNetflix(key: String, episode: Boolean): String {
        if (request.requestedApp != null && request.requestedApp != Streaming.NETFLIX)
            return tr(R.string.msg_a_ligacao_confirmada_e_da_netflix_na_389)
        currentCoroutineContext().ensureActive()
        if (current != Streaming.NETFLIX && !launched) {
            execute(Action("launch_app","Netflix"))
            current = Streaming.NETFLIX
            launched = true
        }
        currentCoroutineContext().ensureActive()
        return execute(Action(if (episode && request.retry) "retry_episode" else "open_content",key))
    }

    private suspend fun movie(preferred: String, start: Boolean): String {
        val choices = picks.ranked(request.text,request.previous,recent).filter { row ->
            val specified = request.requestedApp
            specified == null || (row.offers.isEmpty() && specified==Streaming.NETFLIX && row.provider=="Netflix") ||
                row.offers.any { it.app==specified }
        }
        val choice = picks.find(preferred)
        val pick = choice?.takeIf { it in choices && (it.title != request.previous || choices.size == 1) }
            ?: choices.firstOrNull()
            ?: return tr(R.string.msg_nenhum_titulo_da_selecao_cumpre_os_f_390)
        remember(pick.title)
        val reply = picks.describe(pick)
        return if (!start || request.noPlayback) tr(R.string.msg_reply_npode_dizer_abre_esse_ou_suger_391, reply)
            else "$reply\n" + openItem(pick)
    }
    private suspend fun openItem(item:LibraryItem):String {
        val target=picks.viewing.target(item,request.requestedApp)
            ?: return tr(R.string.msg_sem_plataforma_compativel_incluida_o_392)
        if (current!=target) execute(Action("launch_app",target.label))
        current=target
        return execute(Action("open_content",item.title))
    }
    private suspend fun episode(ep: Episode?, start: Boolean): String {
        if (ep == null) return clarify()
        remember(ep.key)
        val info = ep.label
        return if (!start || request.noPlayback) tr(R.string.msg_info_ndiga_abre_esse_para_ver_393, info)
            else "$info\n" + openNetflix(ep.key,true)
    }
    private fun clarify(): String {
        if (request.number == null && request.episodePrompt) {
            val possible = SceneIndex.search(request.text,request.series,3)
            if (possible.isNotEmpty()) return tr(R.string.msg_qual_destes_episodios_nao_iniciei_a_394)+
                possible.joinToString("\n") { (ep,hint) -> ep.key+" · "+hint.take(110) }
        }
        return request.episodeQuestion()
    }
    private fun list(show: String, season: Int): String {
        val name = Catalogue.show(show) ?: request.series ?: return tr(R.string.msg_serie_fora_do_indice_395)
        val entries = Catalogue.episodes.filter { it.series == name && (it.season == season || season == 0) }
        return if (entries.isEmpty()) tr(R.string.msg_temporada_nao_indexada_396)
        else entries.joinToString("\n",limit=100) { "T${it.season}E${it.episode} (#${it.number}) ${it.name}" }
    }

    suspend fun run(a: Action, season: Int = 0, number: Int = 0, start: Boolean? = null): String {
        if (lookupOnly && a.op in setOf("navigate","press_key","input_text","close_app","power_on","power_off"))
            return tr(R.string.msg_apenas_informacao_solicitada_398)
        if (a.op == "search_catalog") return picks.shortlist(
            (request.text+" "+a.arg).take(1250),request.previous,recent)
        if (a.op == "find_scene") {
            val matches = SceneIndex.search(a.arg.ifBlank { request.text },request.series)
            return if (matches.isEmpty()) tr(R.string.msg_sem_correspondencia_no_indice_399) else
                matches.joinToString("\n") { (ep,hint) -> ep.label+" · "+hint }
        }
        if (a.op == "list_episodes") return list(a.arg,season)
        if (a.op == "launch_app") {
            if (lookupOnly || complete || (launched && current == Streaming.find(a.arg))) return tr(R.string.msg_sem_nova_abertura_400)
            val target = Streaming.find(a.arg) ?: return tr(R.string.msg_aplicacao_desconhecida_401)
            if ((known != null || request.wantsMovie) && target != Streaming.NETFLIX) return tr(R.string.msg_use_a_netflix_para_este_pedido_402)
            val reply = execute(a)
            current = target
            launched = target == Streaming.NETFLIX
            return reply
        }
        if (a.op == "open_content" && a.arg.matches(Regex("[0-9]{6,10}")) && a.arg !in request.text)
            return tr(R.string.msg_use_o_titulo_em_vez_de_um_identifica_403)
        if (a.op !in setOf("open_content","search_content","recommend_movie","open_episode","clarify_episode","play"))
            return execute(a)
        mediaResult?.let { return it }
        val result = when {
            request.resume && !request.noPlayback -> execute(Action("play"))
            known != null -> episode(known,request.retry || request.startEpisode || start == true)
            a.op == "open_episode" -> {
                val ep = if (request.number != null && request.series != null) null
                    else Catalogue.episode(a.arg) ?: Catalogue.resolve(a.arg,season,number)
                episode(ep,request.startEpisode || start == true)
            }
            a.op == "clarify_episode" -> clarify()
            request.again && Catalogue.episode(request.previous) != null -> episode(Catalogue.episode(request.previous),true)
            request.again && picks.find(request.previous) != null -> openItem(picks.find(request.previous)!!)
            a.op == "recommend_movie" || request.wantsMovie ->
                movie(a.arg,request.startMovie || (start == true && !request.wantsMovie))
            request.noPlayback -> tr(R.string.msg_nenhuma_reproducao_iniciada_404)
            request.episodePrompt && request.number != null -> request.episodeQuestion()
            a.op == "open_content" && (picks.find(a.arg) != null || Catalogue.film(a.arg) != null) && current == null -> openNetflix(a.arg,false)
            else -> execute(a)
        }
        mediaResult = result
        return result
    }
}
