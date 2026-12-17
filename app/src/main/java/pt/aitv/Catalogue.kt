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
    val films get() = listOf(
        Film("81458416","Glass Onion","misterio comedia policial divertido crime",tr(R.string.msg_um_detetive_um_bilionario_e_um_grupo_583),"Glass Onion: Um Mistério Knives Out"),
        Film("81161626","Alerta Vermelho","acao comedia aventura assalto divertido",tr(R.string.msg_um_agente_e_um_ladrao_precisam_de_tr_584),"Red Notice"),
        Film("81309354","O Projeto Adam","ficcao cientifica aventura familia futuro tempo",tr(R.string.msg_um_piloto_viaja_no_tempo_e_conhece_a_586),"The Adam Project"),
        Film("80230399","Resgate","acao luta adrenalina intenso suspense",tr(R.string.msg_um_mercenario_tenta_tirar_um_rapaz_d_587),"Extraction"),
        Film("81277950","Enola Holmes","misterio aventura familia detetive leve",tr(R.string.msg_a_irma_de_sherlock_investiga_o_desap_588)),
        Film("81399614","A Família Mitchell e a Revolta das Máquinas","animacao familia criancas comedia robos",tr(R.string.msg_uma_viagem_em_familia_acaba_numa_bat_590),"The Mitchells vs. the Machines"),
        Film("81043665","Continência ao Amor","romance romantico musica drama",tr(R.string.msg_uma_cantora_e_um_militar_combinam_um_591),"Purple Hearts"),
        Film("80196789","Bird Box","terror suspense medo apocalipse",tr(R.string.msg_uma_familia_precisa_de_viajar_de_olh_592)),
        Film("81252357","Não Olhe para Cima","comedia satira ficcao cientifica politica",tr(R.string.msg_dois_cientistas_tentam_alertar_o_mun_594),"Don't Look Up"),
        Film("80183187","Klaus","animacao familia criancas natal leve",tr(R.string.msg_um_carteiro_e_um_fabricante_de_brinq_595)),
        Film("81268316","A Sociedade da Neve","drama real sobrevivencia intenso",tr(R.string.msg_baseado_num_acidente_aereo_nos_andes_596),"Society of the Snow"),
        Film("81157729","Rebel Ridge","acao suspense policial crime",tr(R.string.msg_um_ex_militar_confronta_a_policia_lo_597)),
        Film("80223779","História de um Casamento","drama familia emocional",tr(R.string.msg_a_separacao_de_um_casal_contada_pelo_598),"Marriage Story"),
        Film("80175798","O Irlandês","crime mafia drama gangster",tr(R.string.msg_uma_historia_de_lealdade_e_arrependi_599),"The Irishman"),
        Film("81498621","Guerreiras do K-Pop","animacao musical familia aventura musica",tr(R.string.msg_um_grupo_de_estrelas_do_pop_combate_601),"KPop Demon Hunters"),
        Film("81080637","Virando a Mesa do Poder","documentario real politica",tr(R.string.msg_quatro_mulheres_desafiam_candidatos_602),"Knock Down the House"),
        Film("81001887","Esquadrão 6","acao aventura",tr(R.string.msg_uma_equipa_de_agentes_encena_a_propr_603),"6 Underground"),
        Film("80240715","Roma","drama historico",tr(R.string.msg_a_rotina_de_uma_familia_na_cidade_do_604))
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
