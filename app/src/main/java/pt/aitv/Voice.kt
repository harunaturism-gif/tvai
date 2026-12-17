package pt.aitv

/** The command language is detected per clause. Titles and keyboard input remain verbatim. */
internal object Voice {
    private val joint=Regex("""\s+(?:y|luego|et|puis|und|dann|и|затем|and|e)\s+(?=(?:open|turn|set|pause|play|lower|raise|abr|deslig|baix|aument|mete|coloca|paus|apaga|enciende|baja|sube|pon|cancela|busca|ouvre|éteins|allume|baisse|monte|mets|annule|cherche|öffne|schalt|stell|mach|lauter|leiser|suche|откр|включ|выключ|уменьш|увелич|постав|установ|найди|отмени))""",RegexOption.IGNORE_CASE)
    private val international=Regex("""(?<![\p{L}\d])(abre la|muestra|montre|zeige|zeig|spiele|lis|reproduce|apaga|enciende|apagar|volumen|baja|sube|busca|proxima|empfiehl|ver otra|recomienda\w*|haut|bas|lecture|reproducir|elige|pelicula|temporizador de apagado|busca en|busca videos|ouvre|etein\w*|allume|mets|baisse|monte|minuterie|choisis|serie similaire|recommande|cherche|reprends|passer|offne|schalt\w*|ausschalten|lautstarke|wahle|film fur|suche|leiser|lauter|wecker|abbrechen|minuten|телевизор\w*|[а-я]+|mando|fernbedienung|telecommande|teclado de tv|clavier|tastatur|escribe|ecris|schreib\w*|silencio|muet|stummschalten|fortsetzen|reanuda|continuar|siguiente|prochain|nachste|omitir|saltar la|passer le|uberspringen|elige|volume auf|regle|otra|otro|autre|anderen|deja vu|ya vi|bereits gesehen|where can i|donde|ou voir|wo kann|zuruck|gauche|droite|izquierda|derecha|arriba|abajo|links|rechts|oben|unten|atras|retour|menu principal|cancela el|cancelar el|annule|wiedergabe|weiter|recommend|turn off|in an hour|subir el|bajar el|recule|avance rapide)(?![\p{L}\d])""")
    private val input=Regex("""^(?:escreve|digita|type|escribe|écris|saisis|schreib[e]?|введи|напиши)\s+(.+)$""",RegexOption.IGNORE_CASE)
    fun canonical(raw:String):String {
        val text=raw.trim()
        if(plain(text)=="type on tv") return text
        input.matchEntire(text)?.let {return "Escreve "+it.groupValues[1]}
        if(!international.containsMatchIn(plain(text))) return raw
        if(Regex("""(?<![\p{L}\d])(do not|don.t|never|nicht|ne pas|не|no apagues|no enciendas)(?![\p{L}\d])""").containsMatchIn(plain(text)))return "Não executar"
        return text.split(Regex("""[,;!]\s*""")).flatMap {it.split(joint)}
            .filter {it.isNotBlank()}.joinToString(", "){clause(it)}
    }
    private fun clause(raw:String):String {
        val q=plain(raw.trim()).trimEnd('.','?','!')
        fun has(r:String)=Regex("""(?<![\p{L}\d])(?:$r)(?![\p{L}\d])""").containsMatchIn(q)
        if(has("ne|pas|nicht|no apagues|no enciendas|не|никогда|never|don't|do not|nao"))return "Não executar"
        if(has("foto|photo|bild|фото|фотографию") && has("muestra|mostrar|montre|zeige|zeig|покажи"))return "Mostra esta foto"
        if(has("video|видео") && has("reproduce|muestra|montre|lis|spiele|zeig|покажи|воспроизведи"))return "Reproduz este vídeo"
        if(has("pelicula|film|serie|фильм|сериал") && has("parecid\\w*|similar|similaire|ahnlich\\w*|похож[а-я]*")) {
            val name=Regex("""(?:parecid\w* (?:a|con)|similar a|similaire a|ahnlich wie|похож[а-я]* на) (.+)""").find(q)?.groupValues?.get(1)
            if(!name.isNullOrBlank())return (if(has("serie|сериал"))"Sugere uma série parecida com " else "Sugere um filme parecido com ")+name
        }
        val number=Regex("""\b[0-9]{1,4}\b""").find(q)?.value
        if(has("cancela\\w*|annul\\w*|arrete|abbrechen|stoppen|loschen|отмен\\w*|отмен[а-я]*|сбрось|cancel") &&
            has("temporizador|timer|minuterie|wecker|таимер[а-я]*"))return "Cancela o temporizador"
        if(has("intro|introduccion|generique|застав[а-я]*") && has("omitir|salt[ae]r?|passer|passe|uberspringen|пропуст[а-я]*"))return "Pular introdução"
        if(has("resumen|resume precedent|ruckblick|предысторию") && !has("play"))return "Pular resumo"
        if(has("siguiente|prochain|proxima|nachste|следующ[а-я]*") && has("episod\\w*|folge|сер[а-я]*"))return "Próximo episódio"
        if(q.startsWith("turn off") && Regex("""^turn off( the)?( tv| television)?( (in|after) .+)?( please)?$""").matches(q))return raw
        if(q.startsWith("turn off") && !has("sound|volume|mute"))return "Não executar"
        if(has("apaga\\w*|etein\\w*|ausschalten|schalte aus|schalt\\w*.*aus|выключ[а-я]*|отключ[а-я]*|minuterie|temporizador|таимер") &&
            !has("sonido|son|ton|звук|sound|som|volume|volumen")) {
            val hour=has("horas?|hours?|heures?|stunden?|час[а-я]*")
            val minute=has("minutos?|minutes?|minuten?|минут[а-я]*")
            if(hour || minute){
                val n=number?.toIntOrNull() ?: when {
                    has("dos|deux|zwei|две|два|two")->2
                    has("treinta|trente|dreissig|тридцать|thirty")->30
                    has("un|una|une|einer?|einem|eine|an|one|одну|один")->1
                    else->return "Tempo inválido"
                }
                if(hour && minute)return raw
                return "Desliga daqui a $n "+if(hour)"horas" else "minutos"
            }
            if(!Regex("""(?:apaga(?:r)? (?:la tv|el televisor|la television|tv)|etein\w* (?:la )?(?:tv|television|tele)|(?:tv |fernseher )?ausschalten|schalte? (?:den )?(?:fernseher|tv) aus|выключи (?:телевизор|тв))""").matches(q)) return "Não executar"
            if(number!=null || has("dans|in|en|через|timer|temporizador|minuterie|таимер|a las|um|later"))return "Tempo inválido"
            return "Desliga a TV"
        }
        if(has("silencio|silencia|muet|stummschalten|ton aus|выключи звук|без звука|apaga el sonido")) return "Mute"
        if(has("activa el sonido|remets le son|ton an|включи звук")) return "Unmute"
        if(has("volumen|volume|lautstarke|громкост[а-я]*|leiser|lauter|тише|громче|baisse le son|monte le son")) {
            if(number!=null)return "Mete o volume a "+number
            if(has("baja\\w*|baisse|leiser|тише|уменьш[а-я]*|lower|baix\\w*"))return "Baixa o volume"
            if(has("sube|monte|lauter|громче|увелич[а-я]*|raise|aument\\w*"))return "Aumenta o volume"
            return "Volume"
        }
        if(has("pausa|pause|пауза|паузу|anhalten")) return "Pausa"
        if(has("reanuda|reprends|fortsetzen|weiter|продолж[а-я]*|continuar"))return "Retoma"
        if(has("ya vi|deja vu|bereits gesehen|уже видел|уже смотрел"))return "Já vi essa"
        if(has("otra|otro|autre|anderen|другую|другои"))return "Sugere outro"
        if(has("pelicula|peliculas|film|serie|фильм|сериал|movie|series") && has("elige|choisis|recomienda\\w*|recommande|wahle|empfiehl|подбер[а-я]*|посоветуи|выбери|recommend|pick")) {
            val kind=if(has("serie|series|сериал")) "uma série" else "um filme"
            val genre=when {
                has("horror|terror|horreur|ужасов")->" de terror"
                has("comedia|comedie|komodie|комедия|comedy")->" de comédia"
                else->""
            }
            return "Escolhe $kind$genre"
        }
        if(has("enciende|allume|einschalten|schalte.*ein|включи телевизор"))return "Liga a TV"
        val phrase=Regex("""^(abre la|ouvre|öffne|открой|запусти|busca|buscar|cherche|recherche|suche|найди|поищи|dónde ver|où voir|где смотреть|wo kann ich sehen)\s+(.+)""",RegexOption.IGNORE_CASE).matchEntire(raw)
        if(phrase!=null) {
            val word=plain(phrase.groupValues[1])
            val title=phrase.groupValues[2].replace(Regex("""^(?:la |le |die |el |nach |la película |vídeos de |videos de )""",RegexOption.IGNORE_CASE),"")
            return when(word){
                "abre la","ouvre","offne","открои","запусти"->"Abre "+title
                "donde ver","ou voir","где смотреть","wo kann ich sehen"->"Onde ver "+title
                else->"Procura "+title
            }
        }
        return when(q){
            "izquierda","gauche","links","влево"->"Esquerda"
            "derecha","droite","rechts","вправо"->"Direita"
            "arriba","haut","oben","вверх"->"Cima"
            "abajo","bas","unten","вниз"->"Baixo"
            "atras","retour","zuruck","назад"->"Voltar"
            "menu principal","домои","главная"->"Home"
            "воспроизведи","wiedergabe","reproducir","lecture"->"Play"
            "avance rapide","вперед"->"Avançar"
            "recule","перемотаи назад"->"Retroceder"
            else->raw
        }
    }
}
