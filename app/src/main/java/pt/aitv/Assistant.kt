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
    val bt = if (Build.VERSION.SDK_INT >= 28) BluetoothRemote(application) else null
    var devices by mutableStateOf(vault.devices())
        private set
    val tv get() = devices.firstOrNull()
    var found by mutableStateOf(listOf<Tv>())
    private val scanner = Discovery(application) { device ->
        viewModelScope.launch {
            found = (found.filterNot { it.host == device.host } + device).takeLast(25)
            val current = tv
            // A name alone never establishes trust. Validate the existing public key first.
            if (current != null && !state.value.ready && current.name == device.name && current.host != device.host && busy.isEmpty()) {
                val moved = current.copy(host=device.host,port=device.port)
                if (runCatching { connection.connect(moved) }.isSuccess && tv == current) remember(moved)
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
                    if (newConfig != libraryConfig) snapshot = LibrarySnapshot(newConfig.country)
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
        val chosen = chats.getOrNull(index) ?: ThreadLog()
        saveChats(listOf(chosen) + chats.filterIndexed { i,t -> i != index && t.lines.isNotEmpty() })
        draft = ""
        page = Page.CHAT
    }
    fun clearChats() { if (busy.isEmpty()) saveChats(listOf(ThreadLog())) }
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
        viewModelScope.launch { runCatching { connection.connect(device) }.onFailure { notice = "TV indisponível. Vou voltar a tentar." } }
    }
    fun forget(device: Tv) {
        if (busy.isNotEmpty()) return
        if (alarm.targetId() == device.pin) { notice = "Cancele primeiro o temporizador."; return }
        if (tv == device) connection.close()
        devices = devices - device
        vault.save(devices)
    }
    fun extra(device: Tv, code: String) {
        viewModelScope.launch {
            val updated = device.copy(extra=code)
            if (code.isEmpty() && alarm.targetId() == device.pin && timer.onTv) {
                notice = "Cancele o temporizador da TV antes de remover o código."
                return@launch
            }
            if (code.isNotEmpty() && withContext(Dispatchers.IO) { Bridge.call(updated,"status") } == null) {
                notice = "Não foi possível autenticar o complemento. Verifique o código e o serviço."
            } else { remember(updated); notice = if (code.isEmpty()) "Código removido." else "Complemento autenticado." }
        }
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
        val picks = Picks(snapshot,taste)
        running = viewModelScope.launch {
            val contextApp = Streaming.entries.find { it.pkg == state.value.app } ?: prior.app
            val executor = Executor(target,connection,alarm,
                scan = { scanner.start(); delay(2000); found.size },
                bluetooth = { key -> Build.VERSION.SDK_INT >= 28 && bt?.connected?.value == true && bt.press(key) },
                confirm = {
                    val request = CompletableDeferred<Boolean>()
                    decision = request; asking = true
                    try { withTimeoutOrNull(45000) { request.await() } == true } finally { asking = false }
                },contextApp,prior.title,picks)
            var source = ""
            var reply = "Execução cancelada. As ações já enviadas podem ter efeito."
            try {
                reply = withContext(Dispatchers.IO) {
                    if (chosen != null) {
                        source = "Catálogo"
                        val opening = executor.run(Action("launch_app","Netflix"))
                        ensureActive()
                        val result = executor.run(Action("open_content",chosen.title))
                        listOf(opening,result).distinct().joinToString("\n")
                    } else if (manual == null) Agent.run(cfg,text,contextApp,prior.title,prior.lines,{ busy = it },executor::run,remember={ executor.title = it },origin={source=it},picks=picks)
                        .distinct().joinToString("\n")
                    else executor.run(manual)
                }
            } catch (_: CancellationException) { }
            catch (_: Exception) { reply = "Não foi possível concluir o pedido. Verifique a ligação à TV." }
            finally {
                if (!visible) connection.close()
                busy = ""
                timer = alarm.read()
                if (manual == null) {
                    val attempt = if (executor.sentPlayback) java.util.UUID.randomUUID().toString() else ""
                    if (attempt.isNotBlank()) updatePlayback(playback.sent(attempt))
                    val log = ThreadLog((lines + Line(false,reply,source,attempt)).takeLast(100),executor.app,executor.title)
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
        scanner.close(); connection.close(); runCatching { pending?.close() }
        if (Build.VERSION.SDK_INT >= 28) bt?.close()
    }
}
