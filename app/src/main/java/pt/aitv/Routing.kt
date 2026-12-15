package pt.aitv

/** These intents must be recognized before the generic player/navigation parser. */
object Routing {
    fun special(text:String):Action? {
        val q=plain(text).trim()
        fun has(words:String)=Regex("""\b(?:$words)\b""").containsMatchIn(q)
        Regex("""^(?:escreve|digita|type)\s+(.+)$""", RegexOption.IGNORE_CASE).matchEntire(text.trim())?.let {
            if(q!="type on tv") return Action("input_text",it.groupValues[1])
        }
        if (has("nao|never|don't|do not")) return null
        return when {
            has("intro|introducao|abertura|recap|resumo|recapitulacao") && has("pula\\w*|saltar?|salte|skip|ignora\\w*|passa\\w*") ->
                Action(if (has("recap|resumo|recapitulacao")) "skip_recap" else "skip_intro")
            has("avanca\\w*|skip|seek|retrocede\\w*|volta|vai|forward|rewind") && has("segundos?|seconds?|minutos?|minutes?|\\d+s|\\d+min") -> Action("seek")
            has("espelh\\w*|mirror\\w*") -> Action(if(has("parar?|stop|termina\\w*")) "stop_screen_mirroring" else "start_screen_mirroring")
            has("digitar|escrever|teclado|type on tv|keyboard") -> Action("type_on_tv")
            has("esta foto|esta fotografia|essa foto|minha foto|this photo|esta imagem|this picture") -> Action("cast_photo")
            has("este video|esse video|this video|meu video") -> Action("cast_video")
            has("cast|transmitir") && has("audio|musica|music") -> Action("cast_audio")
            has("seleciona|escolhe|select|muda para") && has("tv|televisao") ->
                Action("select_tv",q.replace(Regex("""^(?:seleciona|escolhe|select|muda para)\s+(?:(?:a|the) )?(?:(?:tv|televisao)\b\s*(?:(?:da|do|de) )?)?"""),"").trim().trimEnd('.','!'))
            else -> null
        }
    }
    fun normalize(input:String):String {
        val q=plain(input)
        if(q.startsWith("escreve ") || q.startsWith("digita ") || q.startsWith("type ")) return input
        val fixes=mapOf("netflx" to "Netflix","netfix" to "Netflix","netlfix" to "Netflix","netfilx" to "Netflix","youtub" to "YouTube",
            "deslga" to "desliga","deliga" to "desliga","volme" to "volume","volum" to "volume","pausa" to "pausa","puasa" to "pausa",
            "episdoio" to "episódio","episdio" to "episódio","abrirrr" to "abrir","temporisador" to "temporizador")
        return Regex("""\b[a-zA-Z]+\b""").replace(input) { fixes[it.value.lowercase()] ?: it.value }
    }
    fun seen(text:String)=Regex("""\b(ja (?:vi|assisti|vimos)|already (?:seen|watched)|i saw (?:it|that))\b""").containsMatchIn(plain(text))
    fun again(text:String)=seen(text) || Regex("""\b(nao gostei|outr[oa]|another|didn't like it|diferente)\b""").containsMatchIn(plain(text))
    fun safeSkip(recap:Boolean) = if (recap) "Não consigo detetar o botão de saltar o resumo pelo Wi-Fi. Se estiver selecionado, confirme com OK no comando."
        else "Não consigo detetar o botão de saltar a introdução pelo Wi-Fi. Se estiver selecionado, confirme com OK no comando."
}
