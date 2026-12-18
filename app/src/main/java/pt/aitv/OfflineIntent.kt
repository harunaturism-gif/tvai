package pt.aitv

import java.io.DataInputStream
import kotlin.math.sqrt

/** Read-only intent prediction. Labels can only select a catalog filter or describe a title. */
internal object OfflineIntent {
    private class Feature(val idf:Float,val weights:FloatArray)
    private class Model(val labels:List<String>,val biases:FloatArray,val vocab:Map<String,Feature>)
    private val model by lazy {
        val stream=checkNotNull(javaClass.getResourceAsStream("/offline.bin"))
        DataInputStream(stream.buffered()).use { input ->
            check(input.readInt()==0x54564131)
            val classes=input.readInt()
            val count=input.readInt()
            check(classes in 2..32 && count in 1..50000)
            val labels=ArrayList<String>()
            val bias=FloatArray(classes){labels.add(input.readUTF());input.readFloat()}
            val features=HashMap<String,Feature>(count*2)
            repeat(count) {
                val gram=input.readUTF()
                features[gram]=Feature(input.readFloat(),FloatArray(classes){input.readFloat()})
            }
            Model(labels,bias,features)
        }
    }
    private val words=Regex("[a-zа-я0-9]+")
    private val genres=mapOf("comedy" to "Comédia","horror" to "Terror","family" to "Família",
        "action" to "Ação","romance" to "Romance","mystery" to "Mistério",
        "sci" to "Ficção científica","thriller" to "Suspense")
    private val exclude=Regex("""(?:^|\s)(?:sem|não|nao|nunca|menos|except|without|not|sin|sans|pas|kein\w*|nicht|не|без|no horror|no action)(?:\s|$)""")
    private val series=Regex("""(?:^|\s)(?:serie|series|show|сериал)(?:\s|$)""")
    private val control=Regex("""(?:^|\s)(?:abre|abra|abrir|open|play|reproduz|coloca|mete|liga|deslig\w*|volume|pause|pausa|minutos?|episodio|episode|season|temporada|procura|pesquisa|find|search|onde|where|ок|cast|digita|escreve|type|toca|inicia|assistir|pular|salta|skip)(?:\s|$)""")

    fun predict(text:String):String? {
        val data=model
        val features=HashSet<Feature>()
        for(token in words.findAll(plain(text.take(300)))) {
            val word="_"+token.value+"_"
            for(n in 3..5)for(i in 0..word.length-n) {
                features.add(data.vocab[word.substring(i,i+n)] ?: continue)
            }
        }
        if(features.size<5)return null
        val scores=FloatArray(data.labels.size)
        var length=0.0
        for(feature in features){
            length+=feature.idf*feature.idf
            for(i in scores.indices)scores[i]+=feature.weights[i]*feature.idf
        }
        val norm=sqrt(length).toFloat()
        for(i in scores.indices)scores[i]=scores[i]/norm+data.biases[i]
        val order=scores.indices.sortedByDescending{scores[it]}
        val top=order.first()
        if(scores[top]<0.15f || scores[top]-scores[order[1]]<0.44f)return null
        return data.labels[top].takeUnless {it=="other"}
    }

    data class Suggestion(val item:LibraryItem,val text:String)
    fun suggestion(raw:String,prior:ThreadLog,catalog:Picks):Suggestion? {
        val q=plain(raw).replace(Regex("""[^\p{L}\d ]""")," ").trim()
        if(q.length !in 4..300 || control.containsMatchIn(q) || Streaming.find(q)!=null || Planner.sensitive(raw))return null
        val intent=predict(raw) ?: return null
        val prev=catalog.find(prior.title)
        if(intent=="plot") {
            if(prev==null)return null
            return Suggestion(prev,listOf("**"+prev.title+"**",prev.genres.joinToString(" · ",transform=::genreText),
                prev.minutes.takeIf{it>0}?.let {"$it min"}.orEmpty(),prev.overview).filter{it.isNotBlank()}.joinToString("\n"))
        }
        if(intent=="another" && prev==null)return null
        if(intent!="another" && exclude.containsMatchIn(q))return null
        val genre=genres[intent]
        val kind=if(series.containsMatchIn(q) || intent=="another" && prev?.kind=="tv") "série" else "filme"
        val query=listOfNotNull(kind,genre,raw).joinToString(" ")
        val item=catalog.ranked(query,prior.title,prior.lines).firstOrNull {
            (intent!="another" || it.title!=prior.title) && (genre==null || genre in it.genres)
        } ?: return null
        val reason=genre?.let {tr(R.string.q_reason)+" · **"+genreText(it)+"**\n"}.orEmpty()
        return Suggestion(item,reason+catalog.describe(item))
    }
}
