package pt.aitv

import android.app.Application
import android.os.Build
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*

enum class Page(val label: String, val icon: String) {
    CAST("Google Cast","tv"), TYPE("Escrever na TV","edit"), MIRROR("Espelhamento","tv"), SEASON("Episódios","library"),
    MODEL("IA local","chat"), PREFERENCES("Preferências","gear"),
    CHAT("Conversa","chat"), REMOTE("Comando","remote"), TIMER("Temporizador","clock"),
    LIBRARY("Catálogo","library"), SETUP("Catálogo e memória","gear"),
    DEVICES("Televisões","tv"), SETTINGS("Definições","gear"), HISTORY("Histórico","history")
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
            stage.startsWith("Wi-Fi") -> "Teste o comando da app Google TV no mesmo telemóvel. Verifique VPN e isolamento de clientes no router."
            stage.startsWith("TLS") -> "Reinicie a TV e verifique se o Android TV Remote Service está atualizado."
            stage.startsWith("Identidade") -> "Desbloqueie o telemóvel e volte a tentar."
            else -> "Feche outros pedidos de emparelhamento e tente de novo com a TV ligada."
        }
        return "$stage · ${cause.javaClass.simpleName}\n${cause.message.orEmpty().take(150)}\n\n$hint"
    }
    private val vault = Vault(application)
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
            .onFailure { notice = "Preferências válidas apenas nesta sessão. Não foi possível cifrá-las." }
    }
    fun updatePlayback(value: PlaybackStats) {
        playback = value
        runCatching { vault.put("feedback",if (value.total == 0) "" else value.encode()) }
            .onFailure { notice = "Avaliação guardada apenas nesta sessão." }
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
                    libraryStatus = "Sincronização desligada. Seleção inicial disponível."
                    return@launch
                }
                snapshot = Library.sync(context)
                libraryStatus = if (Picks(snapshot).stale) "Dados com mais de 24 horas. Disponibilidade por confirmar."
                    else "Catálogo recebido · "+snapshot.items.size+" títulos · "+snapshot.country
                if (page == Page.SETUP) page = Page.LIBRARY
                notice = libraryStatus
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val cfg = Library.config(context)
                if (cfg != libraryConfig) {
                    libraryConfig = cfg
                    snapshot = LibrarySnapshot(cfg.country)
                }
                libraryStatus = if (e is java.io.IOException) e.message.orEmpty() else "Falha ao atualizar o catálogo."
                if (page != Page.SETUP) notice = libraryStatus
            } finally { refreshing = false }
        }
    }
    internal val diagnostics=Diagnostics(context)
    internal val cast=Casting(context)
    internal val model=LocalModel()
    private val market=Market(context)
    var viewing by mutableStateOf(Viewing.read(vault.get("viewing")))
        private set
    var nanoEnabled by mutableStateOf(vault.get("nano")!="off")
    var engine by mutableStateOf("Nativo")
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
    fun profile(update:Viewing) {
        viewing=update
        runCatching { vault.put("viewing",viewing.encode()) }.onFailure { notice="Preferências ativas apenas nesta sessão." }
    }
    fun clearMarket() {
        lookup?.cancel();searching=false;results=emptyList();seasonRows=emptyList()
        viewModelScope.launch(Dispatchers.IO) { market.clearCache() }
    }
    fun findTitle(query:String, more:Boolean=false) {
        if(!direct) { notice="A pesquisa por título usa um token de leitura do TMDB. Configure a fonte TMDB.";page=Page.SETUP;return }
        if(!more) { lastQuery=query;searchPage=1 } else searchPage++
        val q=lastQuery
        val number=searchPage
        fetch {
            val rows=market.search(libraryConfig,q,viewing,q.isEmpty(),number)
            publish((if(more) results+rows else rows).distinctBy { it.id })
            if(rows.isEmpty()) notice="Sem resultados nesta página."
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
                notice="Não consegui consultar o TMDB. Verifique a rede e o token."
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
                notice="Plataforma por confirmar. Abra primeiro o serviço pretendido na TV."
                return
            }
            submit("Abre "+app.label+" e procura "+event.show)
        }
    }
    private suspend fun directAction(a:Action):String? {
        return when(a.op) {
            "skip_intro","skip_recap" -> Routing.safeSkip(a.op=="skip_recap")
            "seek" -> "Posicionamento exato indisponível pelo Remote v2. Não avancei o vídeo."
            "next_episode" -> "Próximo episódio indisponível sem identificar o episódio atual."
            "cast_photo","cast_video","cast_audio","type_on_tv","start_screen_mirroring","stop_screen_mirroring" -> {
                if(a.op.startsWith("cast")) castKind=a.op
                page=when(a.op) { "type_on_tv"->Page.TYPE; "start_screen_mirroring","stop_screen_mirroring"->Page.MIRROR; else -> Page.CAST }
                "Abri "+page.label+". Nenhum conteúdo foi enviado."
            }
            "select_tv" -> {
                val match=devices.singleOrNull { a.arg.isNotBlank() && plain(a.arg) in plain(it.name) }
                if(match==null) {page=Page.DEVICES;"Escolha a televisão pretendida."}
                else {
                    withContext(Dispatchers.Main) { remember(match) }
                    connection.connect(match)
                    "Ligação confirmada à televisão selecionada."
                }
            }
            else -> null
        }
    }
    private suspend fun route(raw:String,prior:ThreadLog,app:Streaming?,cfg:Config,executor:Executor,selected:LibraryItem?):String {
        val text=Routing.normalize(raw)
        val q=plain(text)
        val start=System.nanoTime()
        engine=if(selected==null) "Nativo" else "Catálogo"
        suspend fun step(a:Action):String {
            currentCoroutineContext().ensureActive()
            busy=a.label
            val began=System.nanoTime()
            try {
                val result=directAction(a) ?: when(a.op) {
                    "get_streaming_availability" -> if(direct) market.search(libraryConfig,a.arg,viewing).take(4).joinToString("\n") { it.title+" · "+it.where() }.ifBlank{"Sem resultados."}
                        else "Configure o TMDB para consultar a região."
                    else -> executor.run(a)
                }
                diagnostics.event(a.op,began,engine,result)
                return result
            } catch(e:Exception){ diagnostics.event(a.op,began,engine,"",e);throw e }
        }
        if(selected!=null) {
            val target=viewing.target(selected) ?: return selected.where()+"\nNão há acesso incluído ou gratuito confirmado numa plataforma compatível."
            executor.title=selected.title
            val response=step(Action("launch_app",target.label))
            return listOf(response,step(Action("open_content",selected.title))).distinct().joinToString("\n")
        }
        Routing.special(text)?.let { return step(it) }
        val prev=picks.find(prior.title)
        if(prev!=null && Routing.seen(text)) withContext(Dispatchers.Main) { profile(viewing.copy(seen=viewing.seen+prev.preferenceId)) }
        val input=if (prev!=null && Routing.again(text) && !Regex("""\b(filme|serie|movie|series)\b""").containsMatchIn(q))
            if(prev.kind=="tv") "Sugere outra série" else "Sugere outro filme" else text
        val req=MediaRequest(input,prior.title)
        if(req.again && prev!=null) {
            val service=viewing.target(prev) ?: return "Sem plataforma incluída confirmada para este título."
            executor.title=prev.title
            return listOf(step(Action("launch_app",service.label)),step(Action("open_content",prev.title))).distinct().joinToString("\n")
        }
        val lookupTitle=Regex("""^(?:onde (?:posso )?(?:ver|assistir|encontrar)|onde tem|where (?:can i )?watch|pesquisa no catalogo|procura no catalogo)\s+""").find(q)
        if(lookupTitle!=null) {
            val keyword=text.drop(lookupTitle.value.length).trimEnd('?')
            if(!direct) return "Selecione TMDB em Catálogo e memória para consultar a disponibilidade por país."
            val rows=market.search(libraryConfig,keyword,viewing)
            if(rows.isEmpty()) return "Não encontrei esse título no TMDB."
            publish(rows)
            executor.title=rows.first().title
            return "JustWatch · TMDB · "+libraryConfig.country+"\n"+rows.take(4).joinToString("\n") { "**"+it.title+"** · "+it.where() }
        }
        val plan=Planner.plan(input,app,prior.title)
        val scene=req.episodePrompt || Regex("""\b(cena|scene|luta|fight|diz|enfrenta)\b""").containsMatchIn(q)
        if(scene && req.number==null && req.exact()==null && !req.resume && !req.retry && !req.again && !req.wantsMovie && plan.none { it.op in setOf("pause","play","next_episode") }) {
            busy="A comparar episódios"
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
                    if(item.seasons>range.size) availability+="\nTemporadas TMDB consultadas · "+range.joinToString()
                }
            } catch(e:CancellationException){throw e} catch(e:Exception){diagnostics.event("catalog",start,engine,"",e)}
            val hits=if(remote.isEmpty()) local else (local.take(3)+remote.take(3)).distinctBy {it.label}
            if(hits.isNotEmpty()) {
                val best=hits.first()
                val link=best.verified()
                if(link!=null && req.startEpisode && !req.noPlayback && best==Events.quoted(input)
                    && req.requestedApp in listOf(null,Streaming.NETFLIX)) {
                    executor.title=link.key
                    return link.label+"\n"+step(Action("launch_app","Netflix"))+"\n"+step(Action("open_content",link.key))
                }
                events=hits
                return "Encontrei estes candidatos. Escolha um episódio. Quando falta uma ligação verificada, só posso pesquisar a série.\nFonte · "+hits.map {it.source}.distinct().joinToString(" + ")+availability
            }
        }
        if(req.wantsMovie && direct && !Routing.again(input)) {
            busy="A consultar TMDB e JustWatch"
            try {
                val rows=market.search(libraryConfig,input,viewing,true)
                if(rows.isNotEmpty()) publish(rows)
            } catch(e:CancellationException){throw e}
              catch(e:Exception){diagnostics.event("catalog",start,engine,"",e);notice="TMDB indisponível. A usar a seleção guardada."}
        }
        val catalog=picks
        executor.picks=catalog
        val simple=plan.isNotEmpty() && !req.wantsMovie && plan.none { it.op=="clarify_episode" }
        val allowNano=!simple && nanoEnabled && model.ready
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
                if(answer.isNotEmpty()) return "Sem ações na TV\n"+answer
            }
        }
        val use=if(simple || req.noPlayback && req.exact()!=null) Config() else cfg
        engine=if(use.provider==Provider.LOCAL) "Nativo" else use.provider.label
        if(plan.isEmpty() && use.provider==Provider.LOCAL && prev!=null && Regex("""\b(sobre|sinopse|fala|duracao|tempo|quanto|plot|about)\b""").containsMatchIn(q)) return catalog.describe(prev)
        return Agent.run(use,input,app,prior.title,prior.lines,{busy=it},::step,
            remember={executor.title=it},origin={engine=if(it=="Local") "Nativo" else it},picks=catalog,progress={partial=it})
            .distinct().joinToString("\n")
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
            .onFailure { notice = "O Android não permitiu guardar o histórico cifrado." }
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
        if (!value.valid()) { notice = "Verifique o endereço HTTPS, o modelo e a chave."; return }
        if (runCatching { vault.put("config",value.encode()) }.isFailure) {
            notice = "Não foi possível guardar a configuração com segurança."
            return
        }
        config = value
        notice = "Definições guardadas."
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
        viewModelScope.launch { runCatching { connection.connect(device) }.onFailure { notice = "TV indisponível. Vou voltar a tentar." } }
    }
    fun forget(device: Tv) {
        if (busy.isNotEmpty()) return
        if (alarm.targetId() == device.pin) { notice = "Cancele primeiro o temporizador."; return }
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
        if (runCatching { privateAddress(device.host) }.isFailure) { notice = "Introduza um IPv4 privado, como 192.168.1.20."; return }
        stopPairing()
        diagnosis = ""
        stage = "A iniciar"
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
                notice = "Emparelhamento aceite pela televisão."
                page = Page.CHAT
            } catch (e: Exception) { if (isActive) diagnosis = "PIN recusado ou expirado · ${e.javaClass.simpleName}. Volte a emparelhar." }
            finally { if (isActive) { pending = null; pairing = null } }
        }
    }
    fun answer(yes: Boolean) { decision?.complete(yes); asking = false }
    fun cancel() { answer(false); running?.cancel() }
    fun submit(input: String = draft, manual: Action? = null, chosen: LibraryItem? = null) {
        val text = input.trim().take(1000)
        if (busy.isNotEmpty() || (text.isEmpty() && manual == null)) return
        val prior = current
        if (manual == null) {
            draft = ""
            if (Planner.sensitive(text)) { notice = "Pedido sensível bloqueado. Confirme a ação diretamente na TV."; return }
            page = Page.CHAT
        }
        val lines = if (manual == null) prior.lines + Line(true,text) else prior.lines
        if (manual == null) chats = listOf(prior.copy(lines=lines)) + chats.drop(1)
        busy = "A preparar"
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

            var reply = "Execução cancelada. As ações já enviadas podem ter efeito."
            try {
                reply = withContext(Dispatchers.IO) {
                    if(manual==null) route(text,prior,contextApp,cfg,executor,chosen)
                    else { engine="Wi-Fi";executor.run(manual) }
                }
            } catch (_: CancellationException) { }
            catch (e: Exception) {
                diagnostics.event(manual?.op?:"turn",start,engine,"",e)
                reply = "Falha ao executar o pedido. Verifique a ligação e as definições."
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
        cast.close();model.close();market.close()
        scanner.close(); connection.close(); runCatching { pending?.close() }
    }
}

internal fun availableTvs(devices: List<Tv>, found: List<Tv>) =
    found.distinctBy { it.host }.filter { candidate -> devices.none { it.host == candidate.host } }
