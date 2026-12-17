package pt.aitv

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

val LibraryItem.preferenceId: String get() = if (netflixId.isBlank()) id else "netflix:"+netflixId

/** Local only. Genre signals survive even if a liked title leaves the daily sample. */
data class Taste(
    val likes: Map<String,List<String>> = emptyMap(),
    val hidden: Set<String> = emptySet(),
    val genres: Set<String> = emptySet()
) {
    fun like(item: LibraryItem): Taste {
        val updated = if (item.preferenceId in likes) likes - item.preferenceId else
            (likes + (item.preferenceId to item.genres)).entries.toList().takeLast(300).associate { it.key to it.value }
        return copy(likes=updated,hidden=hidden-item.preferenceId)
    }
    fun hide(item: LibraryItem) = copy(likes=likes-item.preferenceId,hidden=(hidden+item.preferenceId).toList().takeLast(500).toSet())
    fun tag(tag: String) = copy(genres=if (tag in genres) genres-tag else genres+tag)
    fun encode(): String {
        val saved = JSONObject()
        likes.forEach { (id,tags) -> saved.put(id,JSONArray(tags)) }
        return JSONObject().put("likes",saved).put("hidden",JSONArray(hidden)).put("genres",JSONArray(genres)).toString()
    }
    companion object {
        fun read(raw: String) = runCatching {
            val root = JSONObject(raw)
            fun list(row: JSONArray) = List(row.length()) { row.getString(it) }
            val likes = root.getJSONObject("likes")
            Taste(likes.keys().asSequence().associateWith { list(likes.getJSONArray(it)) },
                list(root.getJSONArray("hidden")).toSet(),list(root.getJSONArray("genres")).toSet())
        }.getOrDefault(Taste())
    }
}

/** A playback is never inferred from foreground package, audio or a button press.
 * Keep only a random correlation ID and optional answer, without titles or device IDs. */
data class PlaybackStats(val attempts: Map<String,Boolean?> = emptyMap()) {
    val total get() = attempts.size
    val responded get() = attempts.values.count { it != null }
    val successes get() = attempts.values.count { it == true }
    val rate get() = if (responded == 0) null else (100.0 * successes / responded).roundToInt()
    fun sent(id: String = UUID.randomUUID().toString()) =
        PlaybackStats((attempts + (id to null)).entries.toList().takeLast(200).associate { it.key to it.value })
    fun answer(id: String, yes: Boolean) = if (id in attempts) PlaybackStats(attempts + (id to yes)) else this
    fun encode() = JSONArray(attempts.map { (id,status) -> JSONArray().put(id).put(when(status) {
        true -> 1
        false -> -1
        null -> 0
    }) }).toString()
    companion object {
        fun read(raw: String) = runCatching {
            val array = JSONArray(raw)
            PlaybackStats((0 until array.length()).associate {
                val pair = array.getJSONArray(it)
                pair.getString(0) to when(pair.getInt(1)) { 1 -> true; -1 -> false; else -> null }
            })
        }.getOrDefault(PlaybackStats())
    }
}

private fun tokens(value: String) = plain(value).split(Regex("[^a-z0-9]+"))
    .filter { it.length >= 3 && it !in ignored }.map { synonyms[it] ?: it }.toSet()
private val ignored = setOf("uma","para","pra","mim","filme","serie","movie","series","mostra","acha","abre","quero","procurar",
    "gostaria","tipo","sem","com","que","the","and","sugere","ver","assistir","recomenda","netflix","por","favor","combine")
private val synonyms = mapOf("rir" to "comedia","engracado" to "comedia","comedy" to "comedia","romantico" to "romance",
    "romantica" to "romance","susto" to "terror","horror" to "terror","action" to "acao","tiros" to "acao","medo" to "terror",
    "thriller" to "suspense","criancas" to "familia","family" to "familia","infantil" to "familia","mystery" to "misterio",
    "animation" to "animacao","funny" to "comedia","desenho" to "animacao","espacial" to "espaco")

/** Constrain structured requests before allowing the model to rank the shortlist. */
internal class Filters(text: String) {
    private val q = plain(text)
    private fun find(re: String) = Regex(re).find(q)
    val kind = when {
        find("""\b(?:serie|series|show|tv)\b""") != null && find("""\b(?:filme|movie|film)\b""") == null -> "tv"
        find("""\b(?:filme|movie|film|longa)\b""") != null && find("""\b(?:serie|series|show)\b""") == null -> "movie"
        else -> ""
    }
    private val runtime = find("""\b(menos de|ate|no maximo|under|less than|up to|at most)\s+(\d{1,3}|uma?|duas|two|one)\s*(h(?:oras?|ours?)?|m(?:in(?:utos?|utes?)?)?)\b""")
    private val maxTime = runtime?.let {
        val n = when(val num = it.groupValues[2]) {
            "duas","two" -> 2
            "um","uma","one" -> 1
            else -> num.toInt()
        }
        n * (if (it.groupValues[3].startsWith('h')) 60 else 1) -
            (if (it.groupValues[1] in listOf("menos de","under","less than")) 1 else 0)
    }
    private val minRating = find("""(?:nota|avaliacao|rating|score)\s*(?:minima? |de |a partir de |pelo menos |at least |>= ?)?(\d{1,2}(?:[.,]\d)?)""")
        ?.groupValues?.get(1)?.replace(',','.')?.toDoubleOrNull()
    private val ratingSort = find("""bem avaliad|boa[s]? avaliac|top rated|melhor(?:es)? nota|highly rated""") != null
    private val exclude = Regex("""\b(?:sem|nada de|nao quero|without|no)\s+([a-z]+)""").findAll(q)
        .flatMap { tokens(it.groupValues[1]) }.toSet()
    private val terms = tokens(q)-exclude
    private val desired = terms.intersect(setOf("acao","comedia","aventura","suspense","terror","romance","animacao","ficcao","documentario","crime","misterio","drama","fantasia"))

    fun score(item: LibraryItem, liked: Set<String>, bonuses: Map<String,Int>): Double? {
        if (kind.isNotBlank() && item.kind != kind) return null
        if (maxTime != null && item.minutes !in 1..maxTime) return null
        if (minRating != null && (item.rating <= 0.0 || item.rating < minRating)) return null
        val genres = tokens(item.genres.joinToString(" "))
        if (genres.intersect(exclude).isNotEmpty()) return null
        if (desired.isNotEmpty() && genres.intersect(desired).isEmpty()) return null
        val title = tokens(item.title+" "+item.originalTitle)
        val overview = tokens(item.overview)
        return 12.0 * genres.intersect(terms).size + 5.0 * title.intersect(terms).size +
            2.0 * overview.intersect(terms).size + 4.0 * genres.intersect(liked).size +
            genres.sumOf { (bonuses[it] ?: 0).coerceAtMost(3) } +
            if (ratingSort) item.rating else item.rating/20
    }
}

/** No API keys, URLs or arbitrary model-produced IDs pass into the TV control layer. */
class Picks(val snapshot: LibrarySnapshot? = null, val taste: Taste = Taste(),val viewing:Viewing=Viewing()) {
    val synced get() = snapshot != null && snapshot.updatedAt > 0
    val stale get() = synced && System.currentTimeMillis() - snapshot!!.updatedAt >= 86_400_000L
    val items by lazy { if (synced) snapshot!!.items else Starter.items }
    private val tags by lazy { tokens(taste.genres.joinToString(" ")) }
    private val bonuses by lazy { taste.likes.values.flatMap { tokens(it.joinToString(" ")) }.groupingBy { it }.eachCount() }
    fun find(value: String): LibraryItem? {
        if (value.isBlank()) return null
        val key = plain(value.trim())
        return items.firstOrNull { it.id == value } ?: items.singleOrNull { plain(it.title) == key }
            ?: items.singleOrNull { plain(it.originalTitle) == key }
    }
    fun ranked(text: String, previous: String = "", recent: List<Line> = emptyList()): List<LibraryItem> {
        val filter = Filters(text)
        val similar=Regex("""(?:parecid[ao] com|estilo|semelhante a|similar to|like)\s+(.+)""").find(plain(text))
            ?.groupValues?.get(1)?.trim(' ','.','?','!')
        val reference=similar?.let { q -> find(q) ?: Starter.items.firstOrNull { plain(it.title)==q || plain(it.originalTitle)==q } }
        val related=reference?.let {tokens(it.genres.joinToString(" "))}.orEmpty()
        val history = recent.filterNot { it.user }.takeLast(5)
        return items.mapNotNull { item ->
            if (similar!=null && (plain(item.title)==similar || plain(item.originalTitle)==similar)) return@mapNotNull null
            if (item.preferenceId in taste.hidden || viewing.exclude && item.preferenceId in viewing.seen) return@mapNotNull null
            val score = filter.score(item,tags+related,bonuses) ?: return@mapNotNull null
            val access = when {
                item.offers.any(viewing::included) -> 8
                viewing.eligible(item).isNotEmpty() -> 3
                item.offers.isNotEmpty() -> -15
                else -> 0
            }
            val profile = (if(item.language in viewing.languages) 5 else 0) +
                (if(viewing.minutes>0 && item.minutes in 1..viewing.minutes) 4 else 0)
            item to (score + profile + access - (if (previous == item.title) 100 else 0) -
                (if (history.any { item.title in it.text }) 4 else 0))
        }.sortedByDescending { it.second }.map { it.first }
    }
    fun directLink(value: String): String? {
        val id = find(value)?.netflixId ?: return null
        return if (id.matches(Regex("[0-9]{6,10}"))) "https://www.netflix.com/title/"+id+"?source=30" else null
    }
    fun describe(item: LibraryItem): String {
        val meta = listOfNotNull(
            if (item.kind == "tv") tr(R.string.msg_serie_287) else tr(R.string.msg_filme_288),
            item.year.takeIf { it > 0 }?.toString(),
            item.minutes.takeIf { it > 0 }?.let { if (item.kind == "tv") "$it min / ep." else "$it min" },
            item.rating.takeIf { it > 0 }?.let { "TMDB %.1f/10".format(it) },
            snapshot?.takeIf { synced }?.let { item.where()+" · "+it.country+(if (stale) tr(R.string.msg_dados_antigos_443) else "") } ?: tr(R.string.msg_disponibilidade_regional_por_confirm_444)
        ).joinToString(" · ")
        return listOf(tr(R.string.msg_sugiro_445)+item.title+"».",meta,item.overview.take(330).let {
            if (item.overview.length > 330) it.substringBeforeLast(' ')+"…" else it
        }).filter { it.isNotBlank() }.joinToString("\n")
    }
    fun shortlist(query: String, previous: String, recent: List<Line>): String {
        val rows = ranked(query,previous,recent).take(16).map { item ->
            JSONObject().put("offers",item.where()).put("id",item.id).put("title",item.title).put("type",item.kind)
                .put("genres",JSONArray(item.genres)).put("minutes",item.minutes)
                .put("rating",item.rating).put("plot",item.overview.take(220))
        }
        return JSONObject().put("items",JSONArray(rows)).put("country",snapshot?.country.orEmpty())
            .put("updatedAt",snapshot?.updatedAt ?: 0).toString()
    }
}
