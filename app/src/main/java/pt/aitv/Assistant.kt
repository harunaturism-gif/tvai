package pt.aitv

import android.app.Application
import android.os.Build
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*

enum class Page(val titleId: Int, val icon: String) {
    CAST(R.string.msg_google_cast_0,"tv"), TYPE(R.string.msg_escrever_na_tv_1,"edit"), MIRROR(R.string.msg_espelhamento_2,"tv"), SEASON(R.string.msg_episodios_3,"library"),
    MODEL(R.string.msg_ia_local_4,"chat"), PREFERENCES(R.string.msg_preferencias_5,"gear"),
    CHAT(R.string.msg_conversa_6,"chat"), REMOTE(R.string.msg_comando_7,"remote"), TIMER(R.string.msg_temporizador_8,"clock"),
    LIBRARY(R.string.msg_catalogo_9,"library"), SETUP(R.string.msg_catalogo_e_memoria_10,"gear"),
    DEVICES(R.string.msg_televisoes_11,"tv"), SETTINGS(R.string.msg_definicoes_12,"gear"), HISTORY(R.string.msg_historico_13,"history"),
    POWER(R.string.msg_energia_605,"power"), ROUTINES(R.string.msg_rotinas_606,"layers"), MOVIE(R.string.msg_modo_cinema_607,"moon"),
    TOOLS(R.string.msg_mais_ferramentas_656,"library"), SHORTCUTS(R.string.msg_editar_atalhos_610,"edit"), TOUCH(R.string.msg_comando_por_gestos_609,"touch"),
    SCENES(R.string.msg_pesquisa_por_cena_745,"search"), PREMIUM(R.string.premium_plan,"star"), PICKS(R.string.msg_recomendacoes_743,"star");
    val label get()=tr(titleId)
}
data class ThreadLog(val lines: List<Line> = emptyList(), val app: Streaming? = null, val title: String = "") {
    fun json() = JSONObject().put("lines",JSONArray(lines.map { JSONArray().put(it.user).put(it.text).put(it.source).put(it.attempt) }))
        .put("app",app?.label.orEmpty()).put("title",title)
    companion object {
        fun load(input: String) = runCatching {
            val array = JSONArray(input)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                val lines = o.getJSONArray("lines")
                ThreadLog(List(lines.length()) { lines.getJSONArray(it).run { Line(getBoolean(0),getString(1),optString(2,""),optString(3,"")) } },
                    Streaming.find(o.getString("app")),o.getString("title"))
            }
        }.getOrDefault(emptyList()).ifEmpty { listOf(ThreadLog()) }
    }
}

class Assistant(application: Application) : AndroidViewModel(application) {
    init { Identity.networks = application.getSystemService(android.net.ConnectivityManager::class.java) }
    var diagnosis by mutableStateOf("")
    var stage by mutableStateOf("")
    private fun failure(e: Exception): String {
        val cause = generateSequence<Throwable>(e) { it.cause }.take(6).last()
        val hint = when {
            stage.startsWith("Wi-Fi") -> tr(R.string.msg_teste_o_comando_da_app_google_tv_no_15)
            stage.startsWith("TLS") -> tr(R.string.msg_reinicie_a_tv_e_verifique_se_o_andro_17)
            stage.startsWith("Identidade") -> tr(R.string.msg_desbloqueie_o_telemovel_e_volte_a_te_19)
            else -> tr(R.string.msg_feche_outros_pedidos_de_emparelhamen_20)
        }
        return "$stage · ${cause.javaClass.simpleName}\n${cause.message.orEmpty().take(150)}\n\n$hint"
    }
    private val vault = Vault(application)
    internal var shortcuts by mutableStateOf(Shortcuts.read(vault.get("quick6")))
        private set
    internal fun saveShortcuts(value:Shortcuts) {
        shortcuts=value
        runCatching { vault.put("quick6",value.encode()) }.onFailure { notice=tr(R.string.msg_preferencias_ativas_apenas_nesta_ses_29) }
    }
    fun runRoutine(name:String,cmd:String) { submit(name,sequence=routine(cmd)) }
    val alarm = Shutdown(application)
    private val connection = Connection()
    val state = connection.live
    var devices by mutableStateOf(vault.devices().distinctBy { it.pin })
        private set
    val tv get() = devices.firstOrNull()
    var found by mutableStateOf(listOf<Tv>())
    val available get() = availableTvs(devices,found)
    private val scanner = Discovery(application) { device ->
        viewModelScope.launch {
            found = (found.filterNot { it.host == device.host } + device).takeLast(25)
            // A name alone never establishes trust. Validate the existing public key first.
            if(devices.none { it.host==device.host } && busy.isEmpty()) {
                for(saved in devices.filter { it.name==device.name }) {
                    if(saved==tv && state.value.ready) continue
                    val moved=saved.copy(host=device.host,port=device.port)
                    val verified=try {
                        if(saved==tv) connection.connect(moved)
                        else Session(moved).use { it.open() }
                        true
                    } catch(e:CancellationException){throw e} catch(_:Exception){false}
                    if(verified && saved in devices) {
                        val updated=devices.map { if(it==saved) moved else it }
                        runCatching { vault.save(updated) }.onSuccess { devices=updated }
                        break
                    }
                }
            }
        }
    }
    var page by mutableStateOf(Page.CHAT)
    var draft by mutableStateOf("")
    var busy by mutableStateOf("")
    var notice by mutableStateOf("")
    var asking by mutableStateOf(false)
    var pairing by mutableStateOf<Tv?>(null)
    var awaitingPin by mutableStateOf(false)
    var config by mutableStateOf(Config.read(vault.get("config")))
    var timer by mutableStateOf(alarm.read())
    var chats by mutableStateOf(ThreadLog.load(vault.get("threads")))
    val current get() = chats.first()
    private val context = application.applicationContext
    var libraryConfig by mutableStateOf(Library.config(context))
        private set
    var snapshot by mutableStateOf(LibrarySnapshot(libraryConfig.country))
        private set
    var taste by mutableStateOf(Taste.read(vault.get("taste")))
        private set
    var playback by mutableStateOf(PlaybackStats.read(vault.get("feedback")))
        private set
    var refreshing by mutableStateOf(false)
        private set
    var libraryStatus by mutableStateOf("")
        private set
    private var refreshGeneration = 0
    fun updateTaste(value: Taste) {
        taste = value
        runCatching { vault.put("taste",if (value == Taste()) "" else value.encode()) }
            .onFailure { notice = tr(R.string.msg_preferencias_validas_apenas_nesta_se_21) }
    }
    fun updatePlayback(value: PlaybackStats) {
        playback = value
        runCatching { vault.put("feedback",if (value.total == 0) "" else value.encode()) }
            .onFailure { notice = tr(R.string.msg_avaliacao_guardada_apenas_nesta_sess_22) }
    }
    fun refreshLibrary(newConfig: LibraryConfig? = null) {
        if (refreshing) return
        if (newConfig == null && !libraryConfig.valid()) {
            page = Page.SETUP
            return
        }
        refreshGeneration++
        refreshing = true
        libraryStatus = ""
        viewModelScope.launch {
            try {
                if (newConfig != null) {
                    withContext(Dispatchers.IO) { Library.save(context,newConfig) }
                    if (newConfig != libraryConfig) { clearMarket(); snapshot = LibrarySnapshot(newConfig.country) }
                    libraryConfig = newConfig
                }
                if (!libraryConfig.valid()) {
                    libraryStatus = tr(R.string.msg_sincronizacao_desligada_selecao_inic_23)
                    return@launch
                }
                snapshot = Library.sync(context)
                libraryStatus = if (Picks(snapshot).stale) tr(R.string.msg_dados_com_mais_de_24_horas_disponibi_24)
                    else tr(R.string.msg_catalogo_recebido_25)+snapshot.items.size+tr(R.string.msg_titulos_26)+snapshot.country
                if (page == Page.SETUP) page = Page.LIBRARY
                notice = libraryStatus
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val cfg = Library.config(context)
                if (cfg != libraryConfig) {
                    libraryConfig = cfg
                    snapshot = LibrarySnapshot(cfg.country)
                }
                libraryStatus = if (e is java.io.IOException) e.message.orEmpty() else tr(R.string.msg_falha_ao_atualizar_o_catalogo_27)
                if (page != Page.SETUP) notice = libraryStatus
            } finally { refreshing = false }
        }
    }
    internal val diagnostics=Diagnostics(context)
    internal val cast=Casting(context)
    internal val model=LocalModel()
    internal val qwen=Qwen(context)
    internal fun installQwen()=qwen.start(viewModelScope)
    internal fun deleteQwen()=qwen.remove(viewModelScope)
    private val market=Market(context)
    var viewing by mutableStateOf(Viewing.read(vault.get("viewing")))
        private set
    var nanoEnabled by mutableStateOf(vault.get("nano")!="off")
    var engine by mutableStateOf(tr(R.string.native_engine))
    var partial by mutableStateOf("")
    var events by mutableStateOf<List<Event>>(emptyList())
    private var resultsAt by mutableLongStateOf(0)
    var results by mutableStateOf<List<LibraryItem>>(emptyList())
        private set
    private fun publish(rows:List<LibraryItem>) {
        resultsAt=System.currentTimeMillis()
        results=rows
    }
    var seasonItem by mutableStateOf<LibraryItem?>(null)
    var seasonNumber by mutableIntStateOf(1)
    var seasonRows by mutableStateOf<List<Event>>(emptyList())
    var castKind by mutableStateOf("cast_photo")
    var searching by mutableStateOf(false)
    private var lookup:Job?=null
    private var lastQuery=""
    private var searchPage=1
    val direct get()=libraryConfig.base.trimEnd('/')==Library.TMDB_BASE && libraryConfig.valid()
    val picks get()=Picks(if(results.isEmpty()) snapshot else LibrarySnapshot(snapshot.country,resultsAt,results),taste,viewing)
    init { if(nanoEnabled) viewModelScope.launch { model.probe() } }
    fun enableNano(on:Boolean) {
        nanoEnabled=on
        runCatching { vault.put("nano",if(on) "on" else "off") }
    }
    fun downloadModel() { viewModelScope.launch { model.download() } }
    fun toggleSeen(item:LibraryItem) {
        val id=item.preferenceId
        val ids=viewing.seen
        profile(viewing.copy(seen=if(id in ids) ids-id else ids+id))
    }
    fun profile(update:Viewing) {
        viewing=update
        runCatching { vault.put("viewing",viewing.encode()) }.onFailure { notice=tr(R.string.msg_preferencias_ativas_apenas_nesta_ses_29) }
    }
    fun clearMarket() {
        lookup?.cancel();searching=false;results=emptyList();seasonRows=emptyList()
        viewModelScope.launch(Dispatchers.IO) { market.clearCache() }
    }
    fun findTitle(query:String, more:Boolean=false) {
        if(!direct) { notice=tr(R.string.msg_a_pesquisa_por_titulo_usa_um_token_d_30);page=Page.SETUP;return }
        if(!more) { lastQuery=query;searchPage=1 } else searchPage++
        val q=lastQuery
        val number=searchPage
        fetch {
            val rows=market.search(libraryConfig,q,viewing,q.isEmpty(),number)
            publish((if(more) results+rows else rows).distinctBy { it.id })
            if(rows.isEmpty()) notice=tr(R.string.msg_sem_resultados_nesta_pagina_31)
        }
    }
    fun loadSeason(item:LibraryItem,n:Int=1) {
        seasonItem=item;seasonNumber=n;page=Page.SEASON;seasonRows=emptyList()
        fetch { seasonRows=market.season(libraryConfig,item,n) }
    }
    private fun fetch(block:suspend ()->Unit) {
        lookup?.cancel()
        lookup=viewModelScope.launch {
            searching=true
            val start=System.nanoTime()
            try { withContext(Dispatchers.IO){ block() } }
            catch(e:CancellationException){throw e}
            catch(e:Exception) {
                notice=tr(R.string.msg_nao_consegui_consultar_o_tmdb_verifi_32)
                diagnostics.event("catalog",start,"Local","",e)
            } finally { if(isActive) searching=false }
        }
    }
    fun pickEpisode(event:Event) {
        val known=event.verified()
        if(known!=null) submit("Abre "+known.key)
        else {
            // Search the series only after explicit user selection.
            val item=seasonItem?.takeIf { it.title==event.show } ?: picks.find(event.show)
            val app=item?.let {viewing.target(it)} ?: current.app
            if(app==null) {
                notice=tr(R.string.msg_plataforma_por_confirmar_abra_primei_35)
                return
            }
            submit("Abre "+app.label+" e procura "+event.show)
        }
    }
    private suspend fun directAction(a:Action):String? {
        return when(a.op) {
            "skip_intro","skip_recap" -> Routing.safeSkip(a.op=="skip_recap")
            "seek" -> tr(R.string.msg_posicionamento_exato_indisponivel_pe_37)
            "next_episode" -> tr(R.string.msg_proximo_episodio_indisponivel_sem_id_38)
            "cast_photo","cast_video","cast_audio","type_on_tv","start_screen_mirroring","stop_screen_mirroring" -> {
                if(a.op.startsWith("cast")) castKind=a.op
                page=when(a.op) { "type_on_tv"->Page.TYPE; "start_screen_mirroring","stop_screen_mirroring"->Page.MIRROR; else -> Page.CAST }
                tr(R.string.msg_abri_39)+page.label+tr(R.string.msg_nenhum_conteudo_foi_enviado_40)
            }
            "select_tv" -> {
                val match=devices.singleOrNull { a.arg.isNotBlank() && plain(a.arg) in plain(it.name) }
                if(match==null) {page=Page.DEVICES;tr(R.string.msg_escolha_a_televisao_pretendida_41)}
                else {
                    withContext(Dispatchers.Main) { remember(match) }
                    connection.connect(match)
                    tr(R.string.msg_ligacao_confirmada_a_televisao_selec_42)
                }
            }
            else -> null
        }
    }
    private suspend fun route(raw:String,prior:ThreadLog,app:Streaming?,cfg:Config,executor:Executor,selected:LibraryItem?,browse:BrowseRequest?):String {
        val text=when(browse?.page) {
            Page.SCENES->"Qual o episódio em que "+browse.query
            Page.PICKS->(if(browse.series)"Sugere uma série " else "Sugere um filme ")+browse.query
            Page.LIBRARY->"Onde ver "+browse.query
            else->Routing.normalize(Voice.canonical(raw))
        }
        if(selected==null && browse==null && (text=="Não executar" || text=="Tempo inválido"))return tr(R.string.msg_pedido_invalido_646)
        val q=plain(text)
        val start=System.nanoTime()
        engine=if(selected==null) tr(R.string.native_engine) else tr(R.string.msg_catalogo_9)
        suspend fun step(a:Action):String {
            check(browse==null)
            currentCoroutineContext().ensureActive()
            busy=a.label
            val began=System.nanoTime()
            try {
                val result=directAction(a) ?: when(a.op) {
                    "get_streaming_availability" -> if(direct) market.search(libraryConfig,a.arg,viewing).take(4).joinToString("\n") { it.title+" · "+it.where() }.ifBlank{tr(R.string.msg_sem_resultados_43)}
                        else tr(R.string.msg_configure_o_tmdb_para_consultar_a_re_44)
                    else -> executor.run(a)
                }
                diagnostics.event(a.op,began,engine,result)
                return result
            } catch(e:Exception){ diagnostics.event(a.op,began,engine,"",e);throw e }
        }
        if(selected!=null) {
            val target=viewing.target(selected) ?: return selected.where()+tr(R.string.msg_nnao_ha_acesso_incluido_ou_gratuito_45)
            executor.title=selected.title
            val response=step(Action("launch_app",target.label))
            return listOf(response,step(Action("open_content",selected.title))).distinct().joinToString("\n")
        }
        if(browse==null) Routing.special(text)?.let { return step(it) }
        val prev=picks.find(prior.title)
        if(browse==null && !Routing.seen(text) && !Routing.again(text)) {
            OfflineIntent.suggestion(raw,prior,picks)?.let {
                engine=tr(R.string.ai_title)
                executor.title=it.item.title
                return it.text
            }
        }
        if(browse==null && prev!=null && Routing.seen(text)) withContext(Dispatchers.Main) { profile(viewing.copy(seen=viewing.seen+prev.preferenceId)) }
        val input=if (browse==null && prev!=null && Routing.again(text) && !Regex("""\b(filme|serie|movie|series)\b""").containsMatchIn(q))
            if(prev.kind=="tv") "Sugere outra série" else "Sugere outro filme" else text
        val req=MediaRequest(input,prior.title)
        if(browse==null && req.again && prev!=null) {
            val service=viewing.target(prev) ?: return tr(R.string.msg_sem_plataforma_incluida_confirmada_p_48)
            executor.title=prev.title
            return listOf(step(Action("launch_app",service.label)),step(Action("open_content",prev.title))).distinct().joinToString("\n")
        }
        val lookupTitle=Regex("""^(?:onde (?:posso )?(?:ver|assistir|encontrar)|onde tem|where (?:can i )?watch|pesquisa no catalogo|procura no catalogo)\s+""").find(q)
        if(lookupTitle!=null) {
            val keyword=text.drop(lookupTitle.value.length).trimEnd('?')
            if(!direct) return tr(R.string.msg_selecione_tmdb_em_catalogo_e_memoria_49)
            val rows=market.search(libraryConfig,keyword,viewing)
            if(rows.isEmpty()) return tr(R.string.msg_nao_encontrei_esse_titulo_no_tmdb_50)
            publish(rows)
            executor.title=rows.first().title
            return "JustWatch · TMDB · "+libraryConfig.country+"\n"+rows.take(4).joinToString("\n") { "**"+it.title+"** · "+it.where() }
        }
        val plan=Planner.plan(input,app,prior.title)
        val scene=req.episodePrompt || Regex("""\b(cena|scene|luta|fight|diz|enfrenta)\b""").containsMatchIn(q)
        if(browse?.page==Page.SCENES || browse==null && scene && req.number==null && req.exact()==null && !req.resume && !req.retry && !req.again && !req.wantsMovie && plan.none { it.op in setOf("pause","play","next_episode") }) {
            busy=tr(R.string.msg_a_comparar_episodios_52)
            val loaded=seasonRows.takeIf { seasonItem?.title?.let { t-> plain(t) in q }==true }.orEmpty()
            val local=Events.rank(input,loaded)
            var availability=""
            val mentioned=Catalogue.show(text) ?: local.firstOrNull()?.show?.takeIf { plain(it) in q }
                ?: Regex("""(?i)(?:episódio de |episodio de |episode of )(.+?)(?: em que | onde | when | where )""").find(text)?.groupValues?.get(1)
            var remote=emptyList<Event>()
            if(direct && loaded.isEmpty() && mentioned!=null) try {
                val item=market.search(libraryConfig,mentioned,viewing).firstOrNull {
                    it.kind=="tv" && it.seasons>0 && (plain(it.title)==plain(mentioned) || plain(it.originalTitle)==plain(mentioned))
                }
                if(item!=null) {
                    availability="\n"+item.title+" · "+item.where()+" · "+libraryConfig.country+" (JustWatch)"
                    seasonItem=item
                    seasonRows=emptyList()
                    val range=req.season?.takeIf{it in 1..item.seasons}?.let {listOf(it)} ?: (1..minOf(6,item.seasons)).toList()
                    val rows=coroutineScope { range.map { n -> async { market.season(libraryConfig,item,n) } }.awaitAll().flatten() }
                    remote=Events.rank(input,rows)
                    if(item.seasons>range.size) availability+=tr(R.string.msg_ntemporadas_tmdb_consultadas_53)+range.joinToString()
                }
            } catch(e:CancellationException){throw e} catch(e:Exception){diagnostics.event("catalog",start,engine,"",e)}
            val hits=if(remote.isEmpty()) local else (local.take(3)+remote.take(3)).distinctBy {it.label}
            if(hits.isNotEmpty()) {
                val best=hits.first()
                val link=best.verified()
                if(browse==null && link!=null && req.startEpisode && !req.noPlayback && best==Events.quoted(input)
                    && req.requestedApp in listOf(null,Streaming.NETFLIX)) {
                    executor.title=link.key
                    return link.label+"\n"+step(Action("launch_app","Netflix"))+"\n"+step(Action("open_content",link.key))
                }
                events=hits
                return tr(R.string.msg_encontrei_estes_candidatos_escolha_u_55)+hits.map {it.source}.distinct().joinToString(" + ")+availability
            }
        }
        if(browse?.page==Page.SCENES) return tr(R.string.msg_sem_resultados_43)
        if((browse?.page==Page.PICKS || req.wantsMovie && !Routing.again(input)) && direct) {
            busy=tr(R.string.msg_a_consultar_tmdb_e_justwatch_56)
            try {
                val rows=market.search(libraryConfig,input,viewing,true)
                if(rows.isNotEmpty()) publish(rows)
            } catch(e:CancellationException){throw e}
              catch(e:Exception){diagnostics.event("catalog",start,engine,"",e);notice=tr(R.string.msg_tmdb_indisponivel_a_usar_a_selecao_g_57)}
        }
        val catalog=picks
        if(browse!=null) {
            val item=catalog.ranked(input,prior.title,prior.lines).firstOrNull() ?: return tr(R.string.msg_nenhum_titulo_da_selecao_cumpre_os_f_390)
            executor.title=item.title
            return catalog.describe(item)
        }
        executor.picks=catalog
        val simple=plan.isNotEmpty() && !req.wantsMovie && plan.none { it.op=="clarify_episode" }
        // A selected local model never falls through to a cloud conversation.
        val localChat=qwen.selected
        val allowNano=!simple && !localChat && nanoEnabled && model.ready
        if(localChat && !simple && !req.episodePrompt && !scene) {
            engine="Qwen3 · 0.6B"
            busy=engine
            if(req.wantsMovie && plan.any{it.op=="recommend_movie"}) {
                val ranked=catalog.ranked(input,prior.title,prior.lines).take(6)
                if(ranked.isNotEmpty()){
                    val options=ranked.mapIndexed { i,item->"$i "+item.title.take(60)+" "+item.genres.take(3).joinToString() }
                    val result=qwen.answer("Select one title for this request. Return just one integer index. "+raw.take(220)+"\n"+options.joinToString("\n")){}
                    val choice=result.trim().toIntOrNull()?.let { ranked.getOrNull(it) }
                    if(choice!=null) {
                        val turn=MediaTurn(req,app,prior.lines,catalog,{executor.title=it},::step)
                        return plan.map {turn.run(if(it.op=="recommend_movie")Action("recommend_movie",choice.id) else it)}.joinToString("\n")
                    }
                }
            } else if(plan.isEmpty()) {
                return askOnDevice(raw,prior,prev)
            }
        }
        if(allowNano) {
            engine="Nano"; busy="Gemini Nano"
            if(req.wantsMovie) {
                val ranked=catalog.ranked(input,prior.title,prior.lines).take(8)
                val options=ranked.mapIndexed { i,it-> "$i "+it.title+" "+it.overview.take(150) }
                val choice=model.answer("Pick one title for the request. Return only its integer index. "+text+"\n"+options.joinToString("\n")){}
                val picked=choice.toIntOrNull()?.let { ranked.getOrNull(it) }
                if(picked!=null) {
                    val media=MediaTurn(req,app,prior.lines,catalog,{executor.title=it},::step)
                    return plan.map { media.run(if(it.op=="recommend_movie") Action("recommend_movie",picked.id) else it) }.joinToString("\n")
                }
            } else if(plan.isEmpty()) {
                val answer=model.answer("Answer briefly in the user's language about entertainment. No control of a TV. Never claim actions. Context: "+prior.lines.takeLast(4).joinToString { it.text.take(180) }+"\n"+text){partial=it}
                if(answer.isNotEmpty()) return tr(R.string.msg_sem_acoes_na_tv_n_62)+answer
            }
        }
        val use=if(localChat || simple || req.noPlayback && req.exact()!=null) Config() else cfg
        engine=if(use.provider==Provider.LOCAL) tr(R.string.native_engine) else use.provider.label
        if(plan.isEmpty() && use.provider==Provider.LOCAL && prev!=null && Regex("""\b(sobre|sinopse|fala|duracao|tempo|quanto|plot|about)\b""").containsMatchIn(q)) return catalog.describe(prev)
        return Agent.run(use,input,app,prior.title,prior.lines,{busy=it},::step,
            remember={executor.title=it},origin={engine=if(it=="Local") tr(R.string.native_engine) else it},picks=catalog,progress={partial=it})
            .distinct().joinToString("\n")
    }

    // Explicit Qwen turns never enter the action planner, even when the model is missing.
    private suspend fun askOnDevice(raw:String,prior:ThreadLog,item:LibraryItem?):String {
        engine="Qwen3 · 0.6B"
        busy=engine
        if(!qwen.selected)return tr(R.string.q_error)
        val message=tr(R.string.msg_sem_acoes_na_tv_n_62)
        val response=qwen.answer(chatPrompt(raw,prior,item)) {partial=message+it}
        partial=""
        return if(response.isNotBlank())message+response
            else tr(qwen.error.takeIf{it!=0} ?: R.string.q_error)
    }

    private fun chatPrompt(raw:String,prior:ThreadLog,item:LibraryItem?):String {
        val history=prior.lines.takeLast(4).joinToString("\n"){
            (if(it.user) "User: " else "Assistant: ")+it.text.take(115)
        }
        val title=item?.let{it.title.take(80)+" · "+it.overview.take(160)}.orEmpty()
        return "You are TVAI. Answer briefly in the language of the question. Discuss entertainment. "+
            "Never claim TV actions or live availability. If unsure say so. No tool access.\n"+
            "Context: $history\nTitle: $title\nQuestion: "+raw.take(470)
    }

    private var visible = false
    private var running: Job? = null
    private var pairJob: Job? = null
    private var monitor: Job? = null
    private var pending: Pairing? = null
    private var decision: CompletableDeferred<Boolean>? = null
    fun foreground(start: Boolean) {
        visible = start
        monitor?.cancel()
        if (!start) {
            scanner.close()
            if (running?.isActive != true) connection.close()
            return
        }
        scanner.start()
        if (!refreshing && libraryConfig.valid()) {
            val generation = ++refreshGeneration
            viewModelScope.launch {
                val restored = withContext(Dispatchers.IO) {
                    runCatching { Library.schedule(context) }
                    Library.read(context)
                }
                if (refreshGeneration == generation) snapshot = restored
            }
        }
        monitor = viewModelScope.launch {
            timer = alarm.read()
            if (timer.at > System.currentTimeMillis() && timer.exact != alarm.precise && !timer.onTv)
                withContext(Dispatchers.IO) { alarm.restore() }
            var retry = 0
            while (isActive) {
                val target = tv
                if (target != null && !state.value.ready && pairing == null && retry <= 0) {
                    runCatching { connection.connect(target) }
                    retry = 5
                }
                delay(2000)
                retry--
                timer = alarm.read()
            }
        }
    }
    private fun saveChats(updated: List<ThreadLog>) {
        chats = updated.take(18)
        runCatching { vault.put("threads",JSONArray(chats.map(ThreadLog::json)).toString()) }
            .onFailure { notice = tr(R.string.msg_o_android_nao_permitiu_guardar_o_his_63) }
    }
    fun openChat(index: Int = -1) {
        if (busy.isNotEmpty()) return
        events=emptyList()
        val chosen = chats.getOrNull(index) ?: ThreadLog()
        saveChats(listOf(chosen) + chats.filterIndexed { i,t -> i != index && t.lines.isNotEmpty() })
        draft = ""
        page = Page.CHAT
    }
    fun clearChats() { if (busy.isEmpty()) { events=emptyList();saveChats(listOf(ThreadLog())) } }
    fun saveConfig(value: Config) {
        if (!value.valid()) { notice = tr(R.string.msg_verifique_o_endereco_https_o_modelo_64); return }
        if (runCatching { vault.put("config",value.encode()) }.isFailure) {
            notice = tr(R.string.msg_nao_foi_possivel_guardar_a_configura_65)
            return
        }
        config = value
        notice = tr(R.string.msg_definicoes_guardadas_66)
        page = Page.CHAT
    }
    fun remember(device: Tv) {
        if (tv?.pin != device.pin) connection.close()
        devices = listOf(device) + devices.filterNot { it.pin == device.pin }
        vault.save(devices)
    }
    fun select(device: Tv) {
        if (busy.isNotEmpty()) return
        remember(device)
        page = Page.CHAT
        viewModelScope.launch { runCatching { connection.connect(device) }.onFailure { notice = tr(R.string.msg_tv_indisponivel_vou_voltar_a_tentar_67) } }
    }
    fun forget(device: Tv) {
        if (busy.isNotEmpty()) return
        if (alarm.targetId() == device.pin) { notice = tr(R.string.msg_cancele_primeiro_o_temporizador_68); return }
        if (tv == device) connection.close()
        devices = devices - device
        vault.save(devices)
    }
    fun stopPairing() {
        pairJob?.cancel()
        pending?.let { viewModelScope.launch(Dispatchers.IO) { it.close() } }
        pending = null; awaitingPin = false; pairing = null
    }
    fun startPairing(device: Tv) {
        if (busy.isNotEmpty()) return
        if (runCatching { privateAddress(device.host) }.isFailure) { notice = tr(R.string.msg_introduza_um_ipv4_privado_como_192_1_69); return }
        stopPairing()
        diagnosis = ""
        stage = tr(R.string.msg_a_iniciar_70)
        pairing = device
        pairJob = viewModelScope.launch {
            var p: Pairing? = null
            try {
                withContext(Dispatchers.IO) { p = Pairing(device) { stage = it }; p!!.begin() }
                pending = p
                awaitingPin = true
            } catch (e: Exception) {
                runCatching { p?.close() }
                if (isActive) { pairing = null; diagnosis = failure(e) }
            }
        }
    }
    fun pin(code: String) {
        val p = pending ?: return
        awaitingPin = false
        pairJob = viewModelScope.launch {
            try {
                val paired = withContext(Dispatchers.IO) { p.use { it.finish(code) } }
                select(paired)
                notice = tr(R.string.msg_emparelhamento_aceite_pela_televisao_71)
                page = Page.CHAT
            } catch (e: Exception) { if (isActive) diagnosis = tr(R.string.msg_pin_recusado_ou_expirado_e_javaclass_72, e.javaClass.simpleName) }
            finally { if (isActive) { pending = null; pairing = null } }
        }
    }
    fun answer(yes: Boolean) { decision?.complete(yes); asking = false }
    fun cancel() { answer(false); running?.cancel() }
    // A catalogue form is data, never a request to operate the television.
    internal data class BrowseRequest(val page:Page,val query:String,val series:Boolean)
    internal fun browse(page:Page,query:String,series:Boolean=false) {
        val label=when(page){
            Page.SCENES->tr(R.string.msg_pesquisa_por_cena_745)
            Page.LIBRARY->tr(R.string.msg_onde_assistir_651)
            else->if(series) tr(R.string.msg_escolher_uma_serie_650) else tr(R.string.msg_escolher_um_filme_484)
        }
        submit(listOf(label,query).filter{it.isNotBlank()}.joinToString(" · "),browse=BrowseRequest(page,query,series))
    }
    internal fun submit(input: String = draft, manual: Action? = null, chosen: LibraryItem? = null,sequence:List<Action>?=null,browse:BrowseRequest?=null,display:String?=null) {
        val text = input.trim().take(1000)
        if (busy.isNotEmpty() || (text.isEmpty() && manual == null)) return
        val prior = current
        val askOnly=manual==null && chosen==null && sequence==null && browse==null && text.startsWith("/qwen ",true)
        if(!askOnly && manual==null && chosen==null && sequence==null && browse==null) {
            ClockAlarm.time(text)?.let { return action("clock_shutdown",it) }
            val key=plain(text).removePrefix("/").trim()
            val command=shortcuts.saved.entries.firstOrNull { key==plain(it.key) }
            if(text.startsWith("/") && command!=null) return runRoutine(command.key,command.value)
            if(key in setOf("iniciar modo cinema","start movie night","iniciar noche de cine","lancer soiree cinema","filmabend starten","запустить киновечер"))
                return runRoutine(tr(R.string.msg_modo_cinema_607),shortcuts.cinema)
            pageCommand(text)?.let { page=it; draft="";return }
        }
        if (manual == null) {
            draft = ""
            if (browse==null && Planner.sensitive(text)) { notice = tr(R.string.msg_pedido_sensivel_bloqueado_confirme_a_73); return }
            page = Page.CHAT
        }
        val lines = if (manual == null) prior.lines + Line(true,display ?: text) else prior.lines
        if (manual == null) chats = listOf(prior.copy(lines=lines)) + chats.drop(1)
        busy = tr(R.string.msg_a_preparar_74)
        val target = tv
        val cfg = config
        val start=System.nanoTime()
        partial=""; events=emptyList()
        running = viewModelScope.launch {
            val contextApp = Streaming.entries.find { it.pkg == state.value.app } ?: prior.app
            val executor = Executor(target,connection,alarm,
                scan = { scanner.start(); delay(2000); found.size },
                confirm = {
                    val request = CompletableDeferred<Boolean>()
                    decision = request; asking = true
                    try { withTimeoutOrNull(45000) { request.await() } == true } finally { asking = false }
                },contextApp,prior.title,picks)

            var reply = tr(R.string.msg_execucao_cancelada_as_acoes_ja_envia_75)
            try {
                reply = withContext(Dispatchers.IO) {
                    if(askOnly) askOnDevice(text.substringAfter(" ").trim(),prior,picks.find(prior.title))
                    else if(sequence!=null) {
                        engine="Wi-Fi"
                        val log=mutableListOf<String>()
                        if(sequence.isEmpty() || sequence.any {!state.value.permits(it)}) tr(R.string.msg_esta_funcionalidade_nao_foi_anunciad_685)
                        else {
                            for(a in sequence) {
                                ensureActive()
                                if(!state.value.permits(a)){log+=tr(R.string.msg_execucao_interrompida_645);break}
                                busy=a.label
                                val startOp=System.nanoTime()
                                val result=executor.run(a)
                                diagnostics.event(a.op,startOp,engine,result)
                                log+=result
                                partial=log.joinToString("\n")
                            }
                            log.joinToString("\n")
                        }
                    } else if(manual==null) route(text,prior,contextApp,cfg,executor,chosen,browse)
                    else { engine="Wi-Fi";executor.run(manual) }
                }
            } catch (_: CancellationException) { }
            catch (e: Exception) {
                diagnostics.event(manual?.op?:"turn",start,engine,"",e)
                reply = tr(R.string.msg_falha_ao_executar_o_pedido_verifique_76)
            }
            finally {
                diagnostics.event(manual?.op?:"turn",start,engine,reply)
                partial=""
                if (!visible) connection.close()
                busy = ""
                timer = alarm.read()
                if (manual == null) {
                    val attempt = if (executor.sentPlayback) java.util.UUID.randomUUID().toString() else ""
                    if (attempt.isNotBlank()) updatePlayback(playback.sent(attempt))
                    val log = ThreadLog((lines + Line(false,reply,engine,attempt)).takeLast(100),executor.app,executor.title)
                    saveChats(listOf(log) + chats.drop(1))
                } else {
                    if (executor.app != prior.app) saveChats(listOf(prior.copy(app=executor.app)) + chats.drop(1))
                    notice = reply
                }
            }
        }
    }
    fun action(op: String,arg: String = "") = submit("",Action(op,arg))
    override fun onCleared() {
        qwen.stop();cast.close();model.close();market.close()
        scanner.close(); connection.close(); runCatching { pending?.close() }
    }
}

internal fun availableTvs(devices: List<Tv>, found: List<Tv>) =
    found.distinctBy { it.host }.filter { candidate -> devices.none { it.host == candidate.host } }
