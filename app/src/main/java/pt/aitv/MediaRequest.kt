package pt.aitv

/** Conservative local parsing, also used to ground episode references and
 * requested playback when a model is available. */
internal class MediaRequest(val text: String, val previous: String) {
    private val normalized = plain(text).trim()
    private fun has(pattern: String) = Regex("""\b(?:$pattern)\b""").containsMatchIn(normalized)
    val noPlayback = has("so (?:me )?(?:diz|fala|diga|indica|recomenda|quero saber|quero o nome)|sem (?:abrir|tocar|reproduzir|dar play)|nao (?:abra|abre|toca|toque|coloque|reproduza|quero ver|quero abrir)|just tell|do not play|don't (?:play|open)")
    val requestedApp = Streaming.find(text)
    private val another = has("outr[oa]|diferente|mais um|another|something else")
    private val previousEpisode by lazy { Catalogue.episode(previous) }
    val wantsMovie = !has("episodio|episode|temporada|season") &&
        ((has("filme|movie|film|longa|serie|series|show") && has("um filme|uma serie|algum|bom|legal|maneiro|massa|fixe|bacana|escolh\\w*|acha\\w*|sug\\w*|recomen\\w*|indica\\w*|a movie|a film|a series|good|pick|recommend|choose|parecid\\w*|estilo|semelhante|outr[oa]")) ||
            has("quero ver algo|quero ver alguma coisa|algo engracado|alguma coisa engracada|sugere algo|sugere alguma coisa|sugere um titulo|recomenda algo|escolhe algo|algo parecido|alguma coisa para assistir|algo pra ver|something to watch") ||
            (another && previous.isNotBlank() && has("outro|outra|another|sugere|recomenda|indica") && !has("tenta|canal|ligacao|aplicacao|app")))
    private val wantsAction = has("abre|abra|abrir|coloc\\w*|bota\\w*|poe|ponha|mete|toca\\w*|quero ver|quero assistir|assistir|play|open|watch|inicia|reprodu\\w*|manda ver|escolhe e coloca")
    val startMovie = !noPlayback && (wantsAction || (another && has("agora|nesse|esse")))
    val episodePrompt = has("episodio|episode|ep|temporada|season|[st][0-9]+e[0-9]+|[0-9]+x[0-9]+")
    val startEpisode = !noPlayback && (wantsAction || has("mostra|mostre|qual (?:o )?(?:episodio|ep)|em que episodio|que episodio|which episode|proximo|seguinte|anterior|next"))
    val resume = has("play|continua|continue|retoma|retome|resume|despausa") &&
        !has("[0-9]+|proximo|anterior|seguinte") &&
        (has("no episodio|nesse episodio|episodio atual|onde parei|de onde parou|dai|where i left off|current episode") ||
            Regex("""^(?:da |de |d[eê] o |da o )?(?:play|continua|continue|retoma|resume|despausa)(?: ai| pra mim| por favor)?[.!? ]*$""").matches(normalized))
    val again = previous.isNotBlank() && !noPlayback && !resume && (
        normalized.trimEnd('!','.','?') in listOf("mete a dar","mete isso a dar","coloca pra tocar","bota pra rodar","põe a dar","poe a dar","play it","pode abrir","pode dar play","bora ver","manda ver","abre agora","esse mesmo","esse ai","play that") ||
        has("abre|abra|toca|coloca|manda|bota|play|open|poe|ver|assistir") &&
        has("esse|essa|este|esta|isso|aquele|aquela|nele|nela|that one|it|o mesmo|o que voce indicou|esse ai"))
    val retry = has("nao abriu|nao foi|nao funcionou|tenta de novo|tenta outra vez|try again") && previousEpisode != null
    private fun read(pattern: String) = Regex(pattern).find(normalized)?.groupValues?.get(1)?.toIntOrNull()
    val season = read("""\b(?:temporada|season|[st])\s*(\d{1,2})(?:\b|e)""")
        ?: read("""\b(\d{1,2})(?:a|ª)?\s*(?:temporada|season|x)""")
    val number = read("""(?:\b(?:episodio|episode|ep)\.?\s*(?:n[oº]?\.?\s*)?|\d[ex])(\d{1,4})\b""")
    private val mentionedSeries by lazy { Catalogue.show(text) }
    val series get() = mentionedSeries ?: Catalogue.show(previous)
    private val shift = when {
        has("proximo|seguinte|next") -> 1
        has("anterior|previous") -> -1
        else -> 0
    }
    fun exact(): Episode? {
        if (requestedApp != null && requestedApp != Streaming.NETFLIX || resume) return null
        if (retry) return previousEpisode
        if (shift != 0 && previousEpisode != null && number == null && (episodePrompt || normalized.length < 26)) {
            val p = previousEpisode ?: return null
            return if (p.series == "Naruto Shippuden") Catalogue.resolve(p.series,0,p.number + shift)
                else Catalogue.resolve(p.series,p.season,p.episode + shift)
        }
        if (number == null) {
            if (episodePrompt || has("cena|scene|capitulo") || (wantsAction && mentionedSeries != null)) return SceneIndex.exact(text,mentionedSeries)
            return null
        }
        val show = series ?: return null
        val t = season ?: previousEpisode?.takeIf { it.series == show && show != "Naruto Shippuden" }?.season ?: 0
        return Catalogue.resolve(show,t,number)
    }
    fun episodeQuestion(): String = when {
        series == null -> "De que série é o episódio? Pode indicar o nome, a temporada e o episódio?"
        season == null && number != null && series != "Naruto Shippuden" -> "De que temporada de $series é o episódio $number?"
        else -> "Não encontrei uma ligação confirmada para esse episódio de $series. Não iniciei outro por engano."
    }
}
