package pt.aitv

/**
 * Two separate levels of evidence. A scene can only be opened locally if a
 * single curated signature is satisfied. Token overlap is for suggestions
 * and model grounding, never a confidence threshold for automatic playback.
 */
internal object SceneIndex {
    private val aliases = buildMap {
        for (row in """
            morte morreu morre morrendo morrer mortes falecimento falece faleceu dies died death morto killed
            despedida despede despedir goodbye farewell
            ultimas last
            palavras words
            walt walter heisenberg
            cancer cancro
            diagnostico diagnosticado diagnostica diagnosis diagnosed
            primeira primeiro first
            aparicao appearance aparece
            conhece conheceu meets meet met
            encontro meeting
            banheira bathtub tub
            telhado roof rooftop
            mosca fly
            laboratorio lab laboratory
            assalto heist robbery roubo roubam roubando
            trem comboio train
            diga diz fale say
            nome name
            casamento casar casam casou wedding marries
            chegada chega chegou arrives arrival
            beijo beijou beija beijam kiss kisses
            treino treinamento treina treinando training trains
            balao balloon
            agua water
            retorna volta regressa returns
            folha leaf
            liberta solta libertou frees
            recebe recebeu gets receives
            descobre descobriu learns
            noticia news
            luta lutou lutas enfrentou enfrenta batalha briga porrada pancadaria battle battles fights fight fought vs versus
            declara declares declarou
            guerra war
            golfe golf
            loja shop store
            diabo devil
            pepino picles pickle pickles
            coroacao coronation
            elizabeth isabel
            desaparece desapareceu desaparecimento sumiu some desaparecido sumico vanishes disappears disappeared missing
            luzes pisca lights
            natal christmas
            girino tadpole
            adota adotou adopts
            eleven onze
            fecha closes
            portal gate
            canta cantam cantou cantando sings sing
            musica music song cancao
            escapa escapou foge fugiu escapes escaped
            guitarra guitar
            jantar dinner
            familia family
            eva eve
            aniversario birthday
            tempestade storm
            gelo ice
            viraliza viralizou viral
            pai father dad
            violino violin
            branco white
            estrige striga
            baile danceteria ball prom
            real royal
            dragao dragon
            caca cacar hunt hunts hunting
            batismo batizado baptism
            trevas
            julgamento trial
            orfanato orphanage
            xadrez chess
            aprende aprendeu aprender
            torneio tournament
            moscou moscovo moscow
            vence ganha derrota defeats beats
            chave key
            memoria memory
            criacao creation
            escola colegio school
            berlindes marbles
            bolinhas bolinha
            ponte bridge
            vidro glass
            festa party
            wandinha wednesday
            piranhas piranha
            piscina pool
            copa cup
            danca dancando dancou dance dances dancing dancinha
            corpo corpos body bodies
            troca trocam trocar switch swap
        """.trimIndent().lines()) {
            val words = row.split(' ')
            words.forEach { put(it, words.first()) }
        }
    }
    private val ignored = ("qual quais episodio episodios ep serie temporada cena capitulo quero ver assistir " +
        "netflix abre abrir coloca play pra mim que onde como quando uma para por dos das com nao sem " +
        "where when what episode episodes which show scene the that this why who with and watch please " +
        "season series does did").split(' ').toSet()
    private val token = Regex("[a-z0-9]+")
    private fun words(text: String): Set<String> = token.findAll(plain(text))
        .map { it.value }.filter { it !in ignored && (it.length >= 3 || it in aliases || it == "oh" || it == "gi" || it == "c3") }
        .map { aliases[it] ?: it }.toSet()

    private val episodes by lazy { Catalogue.episodes.associateBy { it.videoId } }

    private fun rows(file: String): List<List<String>> =
        requireNotNull(javaClass.getResourceAsStream("/$file.tsv")).bufferedReader().useLines { stream ->
            stream.filter(String::isNotBlank).map { it.split('\t') }.toList()
        }

    private data class Event(val ep: Episode, val hint: String, val signatures: List<Set<String>>)
    private val events by lazy {
        rows("aitv-scenes").map { (id, hint, expressions) ->
            Event(episodes.getValue(id), hint, expressions.split('|').map { words(it) }.onEach { require(it.size >= 2) })
        }
    }

    private data class Entry(val ep: Episode, val hint: String, val keys: Set<String>)
    private val index by lazy {
        val special = events.associateBy { it.ep.videoId }
        rows("aitv-episode-terms").map { (id, tags) ->
            val event = special[id]
            val ep = episodes.getValue(id)
            val hint = event?.hint ?: tags.replace(" ", " · ")
            Entry(ep, hint, words(tags + " " + ep.name + " " + event?.hint.orEmpty()))
        }
    }

    private val frequency by lazy { index.flatMap { it.keys }.groupingBy { it }.eachCount() }

    // Some viewers refer to both anime as "Naruto". A generic series
    // restriction admits both, but a specific title still needs unique evidence.
    private fun inSeries(ep: Episode, series: String?) = series == null || ep.series == series ||
        (series == "Naruto" && ep.series == "Naruto Shippuden")

    private val season = Regex("""\b(?:temporada|season)\s+(\d{1,2})\b""")
    private val contradictory = Regex("""\b(?:nao (?:morre|acontece|desaparece|e|foi)|never|doesn.t|didn.t|not|na verdade|exceto|menos|antes de|depois de|before|after)\b""")

    fun exact(query: String, series: String? = null): Episode? {
        val explicit = Catalogue.show(query)
        val show = if (series.isNullOrBlank()) explicit else Catalogue.show(series) ?: return null
        if (explicit != null && show != explicit && !(explicit == "Naruto" && show == "Naruto Shippuden")) return null
        val normalized = plain(query)
        if (contradictory.containsMatchIn(normalized)) return null
        val requiredSeason = season.find(normalized)?.groupValues?.get(1)?.toIntOrNull()
        val terms = words(query + " " + show.orEmpty())
        return events.singleOrNull { event ->
            inSeries(event.ep, show) && (requiredSeason == null || requiredSeason == event.ep.season) &&
                event.signatures.any { terms.containsAll(it) }
        }?.ep
    }

    fun search(query: String, series: String? = null, limit: Int = 5): List<Pair<Episode, String>> {
        if (limit <= 0 || query.isBlank()) return emptyList()
        val show = if (series.isNullOrBlank()) Catalogue.show(query) else Catalogue.show(series) ?: return emptyList()
        val terms = words(query) - words(show.orEmpty())
        if (terms.isEmpty()) return emptyList()
        val strong = exact(query, show)
        return index.asSequence().filter { inSeries(it.ep, show) }.mapNotNull { item ->
            val score = if (item.ep == strong) Double.MAX_VALUE else
                terms.sumOf { term -> if (term in item.keys) 1.0 / kotlin.math.sqrt(frequency.getValue(term).toDouble()) else 0.0 }
            if (score <= 0.0) null else item to score
        }.sortedByDescending { it.second }.take(limit.coerceAtMost(12)).map { it.first.ep to it.first.hint }.toList()
    }
}
