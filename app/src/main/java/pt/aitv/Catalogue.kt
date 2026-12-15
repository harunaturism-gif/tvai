package pt.aitv

// Only titles, season/episode numbers and public video IDs from the
// Netflix title pages. No user, account or availability data.
internal data class Film(val id: String, val name: String, val tags: String, val reason: String, val alias: String = "")
internal data class Episode(val seriesId: String, val series: String, val season: Int, val episode: Int,
                            val number: Int, val videoId: String, val name: String) {
    val key get() = "$series T${season}E$episode"
    val label get() = if (series == "Naruto Shippuden")
        "$series · Episódio $number (T${season}E$episode) · $name" else "$key · $name"
    fun url(alternate: Boolean = false) =
        "https://www.netflix.com/" + (if (alternate) "title" else "watch") + "/$videoId?source=30"
}

internal object Catalogue {
    val films = listOf(
        Film("81458416","Glass Onion","misterio comedia policial divertido crime","Um detetive, um bilionário e um grupo de amigos numa ilha. É um mistério divertido para tentar resolver antes do final.","Glass Onion: Um Mistério Knives Out"),
        Film("81161626","Alerta Vermelho","acao comedia aventura assalto divertido","Um agente e um ladrão precisam de trabalhar juntos. Junta perseguições, golpes e humor.","Red Notice"),
        Film("81309354","O Projeto Adam","ficcao cientifica aventura familia futuro tempo","Um piloto viaja no tempo e conhece a versão mais nova de si mesmo. Mistura aventura e humor.","The Adam Project"),
        Film("80230399","Resgate","acao luta adrenalina intenso suspense","Um mercenário tenta tirar um rapaz de uma cidade em alerta. É uma boa escolha para quem quer ação sem pausas.","Extraction"),
        Film("81277950","Enola Holmes","misterio aventura familia detetive leve","A irmã de Sherlock investiga o desaparecimento da mãe. É uma aventura leve com pistas para decifrar."),
        Film("81399614","A Família Mitchell e a Revolta das Máquinas","animacao familia criancas comedia robos","Uma viagem em família acaba numa batalha contra robôs. Tem humor visual e ritmo rápido.","The Mitchells vs. the Machines"),
        Film("81043665","Continência ao Amor","romance romantico musica drama","Uma cantora e um militar combinam um casamento por conveniência. A música acompanha a história de amor.","Purple Hearts"),
        Film("80196789","Bird Box","terror suspense medo apocalipse","Uma família precisa de viajar de olhos vendados para sobreviver. A tensão vem do que fica fora de vista."),
        Film("81252357","Não Olhe para Cima","comedia satira ficcao cientifica politica","Dois cientistas tentam alertar o mundo sobre um cometa. É uma sátira sobre a atenção que damos às notícias.","Don't Look Up"),
        Film("80183187","Klaus","animacao familia criancas natal leve","Um carteiro e um fabricante de brinquedos transformam uma vila. Uma boa escolha para uma noite em família."),
        Film("81268316","A Sociedade da Neve","drama real sobrevivencia intenso","Baseado num acidente aéreo nos Andes, acompanha as decisões difíceis dos sobreviventes.","Society of the Snow"),
        Film("81157729","Rebel Ridge","acao suspense policial crime","Um ex-militar confronta a polícia local numa pequena cidade. O suspense cresce a cada confronto."),
        Film("80223779","História de um Casamento","drama familia emocional","A separação de um casal contada pelos dois lados, com diálogos intensos.","Marriage Story"),
        Film("80175798","O Irlandês","crime mafia drama gangster","Uma história de lealdade e arrependimento no mundo do crime, dirigida por Martin Scorsese.","The Irishman"),
        Film("81498621","Guerreiras do K-Pop","animacao musical familia aventura musica","Um grupo de estrelas do pop combate demónios entre concertos. A banda sonora é parte da aventura.","KPop Demon Hunters"),
        Film("81080637","Virando a Mesa do Poder","documentario real politica","Quatro mulheres desafiam candidatos estabelecidos nas eleições americanas. Mostra o trabalho nos bastidores das campanhas.","Knock Down the House"),
        Film("81001887","Esquadrão 6","acao aventura","Uma equipa de agentes encena a própria morte para agir em segredo. Tem grandes perseguições e cenas de ação.","6 Underground"),
        Film("80240715","Roma","drama historico","A rotina de uma família na Cidade do México vista pelos olhos de quem cuida dela. Um drama intimista em preto e branco.")
    )
    private val byName = films.flatMap { f ->
        listOf(f.name,f.alias).filter(String::isNotBlank).map { plain(it) to f }
    }.toMap()
    fun film(title: String) = byName[plain(title.trim())]
    val episodes: List<Episode> by lazy {
        requireNotNull(Catalogue::class.java.getResourceAsStream("/aitv-episodes.tsv"))
            .bufferedReader().useLines { rows -> rows.map { line ->
                val v = line.split('\t',limit=7)
                Episode(v[0],v[1],v[2].toInt(),v[3].toInt(),v[4].toInt(),v[5],v[6])
            }.toList() }
    }
    private val byEpisode by lazy { episodes.associateBy { plain(it.key) } }
    fun episode(key: String) = byEpisode[plain(key)]
    val shows by lazy { episodes.associate { it.series to it.seriesId } }
    private val aliases by lazy {
        (shows.keys.associateBy { plain(it) } + mapOf(
            "naruto shippuuden" to "Naruto Shippuden","naruto shipuden" to "Naruto Shippuden",
            "wednesday" to "Wandinha","squid game" to "Round 6","the queen's gambit" to "O Gambito da Rainha",
            "rick e morty" to "Rick and Morty","tpb" to "Trailer Park Boys"
        )).entries.sortedByDescending { it.key.length }.map {
            Regex("(?<![a-z0-9])" + Regex.escape(it.key) + "(?![a-z0-9])") to it.value
        }
    }
    fun show(text: String): String? {
        val s = plain(text)
        return aliases.firstOrNull { it.first.containsMatchIn(s) }?.second
    }
    fun resolve(series: String, season: Int, number: Int): Episode? {
        val name = show(series) ?: return null
        if (season < 0 || number <= 0) return null
        if (season > 0) {
            episode("$name T${season}E$number")?.let { return it }
            return episodes.singleOrNull { it.series == name && it.season == season && it.number == number }
        }
        // Some series restart numbering every season. Never guess a season there.
        if (name != "Naruto Shippuden" && episodes.any { it.series == name && it.season != 1 }) return null
        return episodes.singleOrNull { it.series == name && it.number == number }
    }
    fun netflixUrl(q: String): String? {
        episode(q)?.let { return it.url() }
        val id = film(q)?.id ?: shows.entries.firstOrNull { plain(it.key) == plain(q) }?.value ?: return null
        return "https://www.netflix.com/title/$id?source=30"
    }
}
