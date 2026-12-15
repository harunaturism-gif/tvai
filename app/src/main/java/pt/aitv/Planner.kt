package pt.aitv

import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

enum class Streaming(val label: String, val pkg: String, val url: String, val pattern: String) {
    NETFLIX("Netflix","com.netflix.ninja","netflix://","netflix"),
    YOUTUBE("YouTube","com.google.android.youtube.tv","https://www.youtube.com","you ?tube"),
    PRIME("Prime Video","com.amazon.amazonvideo.livingroom","https://app.primevideo.com","(?:amazon )?prime(?: video)?"),
    MAX("HBO Max","com.wbd.stream","https://play.max.com","(?:hbo )?max"),
    SPOTIFY("Spotify","com.spotify.tv.android","https://open.spotify.com","spotify"),
    DISNEY("Disney+","com.disney.disneyplus","https://www.disneyplus.com","disney(?: ?plus|\\+)?");
    fun search(query: String): String? {
        val q = URLEncoder.encode(query,"UTF-8").replace("+","%20")
        return when (this) {
            YOUTUBE -> "https://www.youtube.com/results?search_query=$q"
            NETFLIX -> "https://www.netflix.com/search?q=$q"
            PRIME -> "https://app.primevideo.com/search?phrase=$q"
            SPOTIFY -> "https://open.spotify.com/search/$q"
            DISNEY,MAX -> null
        }
    }
    fun title(query: String): String? = when {
        this == NETFLIX && !query.all(Char::isDigit) -> Catalogue.netflixUrl(query)
        this == NETFLIX && query.matches(Regex("[0-9]{6,10}")) -> "https://www.netflix.com/title/$query?source=30"
        this == YOUTUBE && query.matches(Regex("[a-zA-Z0-9_-]{11}")) -> "https://www.youtube.com/watch?v=$query"
        else -> null
    }
    companion object {
        fun find(text: String) = entries.firstOrNull { Regex("(?<![a-z])" + it.pattern + "(?![a-z])").containsMatchIn(plain(text)) }
    }
}
enum class Button(val code: Int, val label: String) {
    UP(19,"Cima"), DOWN(20,"Baixo"), LEFT(21,"Esquerda"), RIGHT(22,"Direita"), OK(23,"OK"),
    HOME(3,"Início"), BACK(4,"Voltar"), MENU(82,"Menu"), SEARCH(84,"Pesquisar"),
    LOUDER(24,"Volume +"), SOFTER(25,"Volume −"), MUTE(164,"Som"),
    PLAY(126,"Reproduzir"), PAUSE(127,"Pausa"), FORWARD(90,"Avançar"), REWIND(89,"Retroceder"),
    ON(224,"Ligar"), OFF(26,"Desligar")
}
data class Action(val op: String, val arg: String = "") {
    constructor(op: String, n: Int) : this(op,n.toString())
    val label get() = operations[op] ?: op
}
val operations = linkedMapOf(
    "skip_intro" to "Saltar introdução","skip_recap" to "Saltar resumo","next_episode" to "Próximo episódio","seek" to "Procurar instante",
    "type_on_tv" to "Escrever na TV","cast_photo" to "Escolher fotografia","cast_video" to "Escolher vídeo","cast_audio" to "Escolher áudio",
    "start_screen_mirroring" to "Espelhar ecrã","stop_screen_mirroring" to "Terminar espelhamento",
    "select_tv" to "Selecionar televisão","get_streaming_availability" to "Consultar plataformas",
    "search_episode" to "Procurar episódio","recommend_content" to "Escolher conteúdo","get_device_state" to "Consultar dispositivo",
    "discover_tv" to "Procurar TVs", "connect_tv" to "Ligar à TV", "power_on" to "Ligar televisão",
    "power_off" to "Desligar televisão", "launch_app" to "Abrir aplicação", "close_app" to "Sair da aplicação",
    "search_content" to "Pesquisar", "open_content" to "Abrir título", "play" to "Reproduzir", "pause" to "Pausa",
    "set_volume" to "Ajustar volume", "adjust_volume" to "Alterar volume", "mute" to "Silenciar", "unmute" to "Ativar som",
    "get_volume" to "Consultar volume", "navigate" to "Navegar", "press_key" to "Enviar tecla", "input_text" to "Escrever",
    "get_screen_state" to "Consultar TV", "schedule_shutdown" to "Programar desligamento",
    "cancel_shutdown" to "Cancelar temporizador", "verify_action" to "Verificar estado",
    "recommend_movie" to "Escolher um filme", "open_episode" to "Identificar episódio",
    "search_catalog" to "Pesquisar no catálogo", "find_scene" to "Localizar uma cena",
    "list_episodes" to "Consultar episódios"
)
fun plain(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT),Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"),"")

object Planner {
    private val risk = Regex("""\b(compr\w*|buy|purchase|rent|alug\w*|instal\w*|desinstal\w*|uninstall|apaga\w*|elimina\w*|delet\w*|repor|reset|factory|subscribe|subscrev\w*|assin\w*|pay|pag\w*|password|senha|pin|cartao)\b""")
    fun sensitive(text: String) = risk.containsMatchIn(plain(text))
    private val split = Regex("""[,;!\n]+|\s+(?:e(?: depois)?|depois|and(?: then)?|then|com|with)\s+(?=(?:(?:o|a|the) )?(?:d[aá] (?:o )?play|regula|ajusta|deixa|bota|põe|abre|abrir|abra|procura|busca|pesquisa|coloca|mete|poe|toca|ver |reprodu|baix|aument|sobe|diminu|volume|deslig|liga|silenci|paus|cancela|open|play|lower|turn|set|switch|increase|reduce|mute|pause|search|find|shut|cancel|go |volta|avanca|retrocede))""", RegexOption.IGNORE_CASE)
    private fun duration(s: String): Int? {
        if ("meia hora" in s || "half an hour" in s) return 30
        var total = 0
        Regex("""\b(\d+|uma?|one|an?|duas|two|tres|three|cinco|five|dez|ten|quinze|fifteen|trinta|thirty)\s*(h(?:oras?|ours?)?|m(?:in(?:utos?|utes?|s)?)?)\b""").findAll(s).forEach {
            val word = it.groupValues[1]
            val n = word.toIntOrNull() ?: when(word) {
                "duas","two" -> 2
                "tres","three" -> 3
                "cinco","five" -> 5
                "dez","ten" -> 10
                "quinze","fifteen" -> 15
                "trinta","thirty" -> 30
                else -> 1
            }
            if (n !in 0..1440) return null
            total += n * if (it.groupValues[2].startsWith('h')) 60 else 1
        }
        if ("hora e meia" in s) total += 30
        return total.takeIf { it in 1..1440 }
    }
    fun cleanTitle(value: String): String = value.trim()
        .replace(Regex("""(?i)^(?:em|no|na|on|do|da)\s+"""),"")
        .replace(Regex("""(?i)(?:\s+|^)(?:pra mim|para mim|por favor|please|pls|pfv|a[ií]|for me)[.!? ]*$"""),"").trim()
    fun currentMedia(value: String) = Regex("""(?:(?:o|a|esse|essa|este|esta|the|this|current|meu) )?(?:episodio|episode|filme|video|serie|conteudo|que estava a dar)(?: atual| de agora)?""").matches(plain(value))
    fun plan(text: String, previousApp: Streaming? = null, previousTitle: String = ""): List<Action> {
        if (sensitive(text)) return emptyList()
        Routing.special(text)?.let { return listOf(it) }
        val clean=Routing.normalize(text)
        if(clean!=text) return plan(clean,previousApp,previousTitle)
        var app = previousApp
        val out = mutableListOf<Action>()
        fun act(op: String,arg: String = "") { out += Action(op,arg) }
        fun key(k: Button) = act("navigate",k.name)
        for (piece in text.split(split)) {
            val raw = piece.trim(' ','.','?','!','"')
            val s = plain(raw)
            if (s.isBlank() || (!s.startsWith("nao ouco") && !s.startsWith("nao consigo ouvir") && Regex("""^(?:nao |nunca |do not |don.t |never )""").containsMatchIn(s))) continue
            fun has(regex: String) = Regex("""\b(?:$regex)\b""").containsMatchIn(s)
            val named = Streaming.find(s)
            val number = Regex("""\b\d{1,4}\b""").find(s)?.value
            val minutes = duration(s)
            val delta = Regex("""\b(?:em|by|mais|menos)\s+(\d{1,2})\b""").find(s)?.groupValues?.get(1)?.toIntOrNull()
            val lower = has("baix\\w*|diminu\\w*|reduz\\w*|lower|reduce|down|quieter|menos")
            val raise = has("sobe|subir|aument\\w*|increase|raise|up|louder|mais")
            when {
                has("cancela\\w*|cancel|remove|anula|parar") && has("temporizador|timer|alarme|desligamento") -> act("cancel_shutdown")
                has("deslig\\w*|apaga|shut|off|sleep|timer|temporizador") && !has("som|sound|mute") -> {
                    if (minutes != null) act("schedule_shutdown",minutes.toString())
                    else if (!has("daqui|em|in|timer|temporizador|minutos?|horas?|after|at|as|minutes?|hours?") && number == null) act("power_off")
                }
                has("liga|ligue|ligar|wake|turn on|switch on|power on") && named == null && !has("som|sound|mute") -> act("power_on")
                has("sai|sair|fech\\w*|close|exit") -> act("close_app")
                has("unmute|reativa|dessilencia") || has("liga|ativa|tira") && has("som|mute") -> act("unmute")
                has("mute|mudo|silenc\\w*|sem som|desliga o som") -> act("mute")
                has("muito alto|alto demais|ta alto|esta alto|too loud|baixa mais|abaixa um pouco|mais baixinho") -> act("adjust_volume","-2")
                has("muito baixo|baixo demais|ta baixo|esta baixo|too quiet|mais um pouco de som|aumenta mais|nao ouco|nao consigo ouvir") -> act("adjust_volume","2")
                has("volume|som|sound|louder|quieter|mais baixo|mais alto|baixinho") -> when {
                    delta != null && (lower || raise) -> act("adjust_volume",(if (lower) -delta else delta).toString())
                    has("baixinho|baixo|low") && !has("mais|um pouco") && number == null -> act("set_volume","15")
                    number != null -> act("set_volume",number)
                    has("baixo|low|baix\\w*|diminu\\w*|lower|reduce|down|quieter|menos") ->
                        if (has("baixo|low") && !has("mais|um pouco")) act("set_volume","15") else act("adjust_volume","-2")
                    has("alto|sobe|subir|aument\\w*|increase|raise|up|louder|mais") -> act("adjust_volume","2")
                    else -> act("get_volume")
                }
                has("pausa\\w*|pause") -> act("pause")
                has("next episode|proximo episodio|episodio seguinte") -> act("next_episode")
                has("avanca\\w*|forward|fast forward") -> key(Button.FORWARD)
                has("retrocede\\w*|retroceder|rewind|recua\\w*") -> key(Button.REWIND)
                has("volta\\w*|back|anterior") -> key(Button.BACK)
                has("home|inicio|principal") -> key(Button.HOME)
                has("cima|up") -> key(Button.UP)
                has("baixo|down") -> key(Button.DOWN)
                has("direita|right") -> key(Button.RIGHT)
                has("esquerda|left") -> key(Button.LEFT)
                has("ok|enter|seleciona") -> key(Button.OK)
                has("menu") -> key(Button.MENU)
                has("escreve|digita|type") -> act("input_text",raw.substringAfter(" ",""))
                has("descobrir|encontra|discover|procurar") && has("tvs?|televisoes|dispositivos") -> act("discover_tv")
                has("conecta|conectar|connect") -> act("connect_tv")
                has("estado|status|ecra|tela|screen") -> act("get_screen_state")
                else -> {
                    if (named != null) { app = named; act("launch_app",named.label) }
                    val search = has("procura\\w*|busca\\w*|pesquisa\\w*|search|find")
                    val opening = has("abre|abra|abrir|open")
                    val watch = has("ver|assistir|coloc\\w*|ponha|mete|poe|toca\\w*|reprodu\\w*|play|watch|inicia|resume|continua\\w*|retoma\\w*")
                    if (!watch && !search && !opening) continue
                    var title = raw
                    if (named != null) title = title.replace(Regex("""(?i)(?:\s*\b(?:na|no|on|from|em|pelo|pela)\s+)?(?:${named.pattern})"""),"")
                    val cleaned = plain(title)
                    val prefix = Regex("""^.*?\b(?:abre|abra|abrir|open|procura\w*|pesquisa\w*|busca\w*|search|find|ver|assistir|coloc\w*|ponha|mete|poe|toca\w*|reprodu\w*|play|watch|inicia|resume|continua\w*|retoma\w*)\b\s*(?:(?:por|for|videos? (?:de|sobre)|videos? of)\s+)*""").find(cleaned)
                    title = title.drop(prefix?.value?.length ?: 0).replace(Regex("(?i)\\s+(a dar|a tocar|por favor|please)$"),"").trim(' ','"','“','”')
                    title = cleanTitle(title)
                    if (opening && !watch && !search && named != null && plain(title) in listOf("", "a", "o", "the", "app", "a app", "o app")) continue
                    if (watch && !search && currentMedia(title)) { act("play"); continue }
                    if (plain(title) in listOf("isso","esse","it","that","outra vez","de novo")) title = previousTitle
                    if (title.isNotBlank()) {
                        if (app == null) {
                            app = if (Catalogue.film(title) != null || Catalogue.show(title) != null) Streaming.NETFLIX else Streaming.YOUTUBE
                            act("launch_app",app.label)
                        }
                        act(if (search) "search_content" else "open_content",title)
                    } else if (watch) act("play")
                }
            }
        }
        val media = MediaRequest(text,previousTitle)
        val ep = media.exact()
        val specific = when {
            previousTitle.isNotBlank() && Routing.again(text) && !media.episodePrompt -> Action("recommend_movie")
            media.resume -> Action("play")
            ep != null -> Action("open_episode",ep.key)
            media.again -> Action("open_content",previousTitle)
            media.wantsMovie -> Action("recommend_movie")
            out.any { it.op == "next_episode" } -> Action("next_episode")
            media.episodePrompt && (media.number != null || media.startEpisode || media.noPlayback) && !out.any { it.op == "play" || it.op == "pause" } ->
                Action("clarify_episode")
            else -> null
        }
        if (specific != null) {
            val others = out.filter { it.op in setOf("set_volume","adjust_volume","mute","unmute","schedule_shutdown","cancel_shutdown","get_volume") }
            return (listOf(specific) + others).take(16)
        }
        return out.take(16)
    }
}
