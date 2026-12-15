package pt.aitv

import kotlin.math.ln
import java.security.MessageDigest

data class Event(val show:String,val absolute:Int,val season:Int,val ep:Int,val title:String,val description:String,val source:String="TMDB") {
    val label get()=show+" · "+(if(absolute>0) "#$absolute · " else "")+
        (if(season>=1900) "$season / ep. $ep" else "T"+season+"E"+ep)+" · "+title
    // TVmaze can group anime by broadcast year. Never substitute that for a Netflix season.
    internal fun verified():Episode? {
        if (source=="TMDB") return null
        return if (season>=1900) Catalogue.episodes.singleOrNull { it.series==show && it.number==absolute }
        else Catalogue.episode("$show T"+season+"E"+ep)
    }
}

/** Sparse local retrieval. Query expansion bridges dubbing terms, and adjacent
 * episode context helps to resolve multi-part story arcs. */
internal object Events {
    private val synonyms=mapOf(
        "volta" to "return","voltar" to "return","regressa" to "return","retorna" to "return",
        "chega" to "return","chegada" to "return","regresso" to "return","back" to "return","returns" to "return",
        "vila" to "village","aldeia" to "village","folha" to "leaf","konoha" to "leaf",
        "morre" to "death","dies" to "death","morte" to "death","mortally" to "death","morreu" to "death",
        "enfrentar" to "fight","enfrenta" to "fight","luta" to "fight","contra" to "fight","confronts" to "fight",
        "batalha" to "fight","confronto" to "fight","hits" to "fight","battle" to "fight","vs" to "fight",
        "poder" to "power","bate" to "knocks","casa" to "house","mosca" to "fly","aparece" to "appears",
        "segredo" to "secret","desaparece" to "vanishing","ataque" to "attack","treino" to "training",
        "sage" to "sage","sabio" to "sage","preso" to "captured","salvar" to "save","porta" to "door",
        "defender" to "protect","professor" to "teacher","escola" to "school","dragao" to "dragon",
        "mae" to "mother","pai" to "father","irmao" to "brother","mundo" to "world","casamento" to "wedding")
    private val stop="and the that who one with from this for into his her was their are about nao sem qual abre quero episodio episode assistir ver mete coloca serie cena diz que pra aquele onde contra uma dos das ela ele what which play give show when where watch season temporada".split(" ").toSet()
    private fun terms(s:String)=Regex("[a-z0-9]+").findAll(plain(s)).map { it.value }.filter {
        it=="vs" || it.length>=3 && it !in stop
    }.map { synonyms[it] ?: it }.toSet()
    private data class Doc(val event:Event,val fingerprints:Set<String> = emptySet()) {
        val head=terms(event.title)
        val body=terms(event.description.replace(Regex("""\b(bring|fight|hold|take|turn|look|give) back\b"""),"$1"))
        val order=terms(event.description).toList()
    }
    private val all by lazy {
        requireNotNull(javaClass.getResourceAsStream("/events.tsv")).bufferedReader().useLines { rows ->
            rows.map {
                val v=it.split('\t')
                Doc(Event(v[0],v[1].toInt(),v[2].toInt(),v[3].toInt(),v[4],v[5],"TVmaze"),v.getOrNull(7)?.split(",").orEmpty().toSet())
            }.toList()
        }
    }
    private val showNames by lazy { all.map {it.event.show}.distinct().sortedByDescending {it.length}.associateBy(::plain) }
    fun quoted(text:String):Event? {
        val phrase=plain(text).substringAfterLast(" diz ",plain(text)).substringAfterLast(" says ")
        val words=Regex("[a-z0-9]+").findAll(phrase).map {it.value}.toList()
        if(words.size !in 4..30) return null
        val key=MessageDigest.getInstance("SHA-256").digest(words.joinToString(" ").toByteArray()).take(12).joinToString(""){"%02x".format(it)}
        return all.singleOrNull { key in it.fingerprints }?.event
    }
    private val weights by lazy {
        all.flatMap { it.head+it.body }.groupingBy { it }.eachCount().mapValues { ln(1.0+all.size/it.value.toDouble()) }
    }
    fun rank(text:String,extra:List<Event> = emptyList()):List<Event> {
        val q=plain(text)
        val show=extra.firstOrNull()?.show ?: Catalogue.show(text) ?: showNames.entries.firstOrNull { it.key in q }?.value
        val quote=quoted(text)
        val actor=terms(show.orEmpty()).takeIf { it.size==1 }.orEmpty()
        val words=terms(text)-(terms(show.orEmpty())-actor)
        val ordered=words.toList()
        if(words.isEmpty()) return emptyList()
        val docs=if(extra.isEmpty()) all else extra.map { Doc(it) }
        return docs.mapIndexedNotNull { i,doc ->
            val event=doc.event
            if (extra.isEmpty() && show!=null && event.show!=show && !(show=="Naruto" && event.show.startsWith("Naruto"))) return@mapIndexedNotNull null
            val near=listOfNotNull(docs.getOrNull(i-1),docs.getOrNull(i+1)).filter { it.event.show==event.show }
            val matches=words.intersect(doc.head+doc.body)
            if ((matches-actor).isEmpty()) return@mapIndexedNotNull null
            val orderBonus=ordered.zipWithNext().sumOf { (a,b) ->
                val from=doc.order.indexOf(a)
                val to=doc.order.indexOf(b)
                when {
                    from<0 || to<=from -> 0.0
                    to-from==1 -> 7.0
                    to-from<=6 -> 2.5
                    else -> 0.0
                }
            }
            val score=words.sumOf { term ->
                val w=weights[term] ?: 3.0
                w * when {
                    term in doc.head -> 1.65
                    term in doc.body -> 1.0
                    // An event referenced on both sides often spans a cut between episodes.
                    else -> 0.9*near.count { term in it.body || term in it.head }
                }
            } + matches.size * 1.4 + orderBonus + (if(event==quote) 100.0 else 0.0) +
                (if(actor.isNotEmpty() && doc.order.firstOrNull() in actor) 2.0 else 0.0) +
                (if(actor.isNotEmpty() && ordered.getOrNull(1)?.let { it in doc.body }==true) 5.0 else 0.0) -
                (if("return" in words && "bring" in doc.body && "return" in doc.body) 4.0 else 0.0)
            event to score
        }.sortedByDescending { it.second }.take(5).map { it.first }
    }
}
