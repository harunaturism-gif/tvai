package pt.aitv

import android.content.*
import android.database.sqlite.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.*
import java.security.MessageDigest

data class Offer(val id:Int,val name:String,val kind:String) {
    val label get()=when(kind) {
        "flatrate" -> tr(R.string.msg_subscricao_560)
        "ads" -> tr(R.string.msg_com_anuncios_561)
        "free" -> tr(R.string.msg_gratuito_691)
        "rent" -> tr(R.string.msg_aluguer_692)
        else -> tr(R.string.msg_compra_693)
    }
    val app get()=when(id) {
        8,1796 -> Streaming.NETFLIX
        9,119 -> Streaming.PRIME
        337 -> Streaming.DISNEY
        1899,384 -> Streaming.MAX
        192 -> Streaming.YOUTUBE
        else -> null
    }
}
val platforms=linkedMapOf(8 to "Netflix",119 to "Prime Video",337 to "Disney+",1899 to "HBO Max",350 to "Apple TV+",531 to "Paramount+",307 to "Globoplay")
data class Viewing(val subs:Set<Int> = setOf(8),val languages:Set<String> = emptySet(),val minutes:Int=0,
    val seen:Set<String> = emptySet(),val exclude:Boolean=true) {
    fun included(o:Offer)=o.kind=="flatrate" && (o.id in subs || (o.id==9 && 119 in subs) || (o.id==384 && 1899 in subs))
    fun eligible(item:LibraryItem) = item.offers.filter { included(it) || it.kind in setOf("free","ads") }
        .sortedByDescending { included(it) }
    fun target(item:LibraryItem,explicit:Streaming?=null):Streaming? {
        if(item.offers.isEmpty()) return if (item.provider=="Netflix") Streaming.NETFLIX else null
        return eligible(item).mapNotNull { it.app }.firstOrNull { explicit==null || it==explicit }
    }
    fun encode()=JSONObject().put("subs",JSONArray(subs)).put("languages",JSONArray(languages))
        .put("minutes",minutes).put("seen",JSONArray(seen.toList().takeLast(1000))).put("exclude",exclude).toString()
    companion object {
        fun read(raw:String)=runCatching {
            val root=JSONObject(raw)
            fun list(key:String)=root.getJSONArray(key).let { a -> List(a.length()){a.getString(it)}.toSet() }
            Viewing(list("subs").map(String::toInt).toSet(),list("languages"),root.getInt("minutes"),list("seen"),root.getBoolean("exclude"))
        }.getOrDefault(Viewing())
    }
}
fun LibraryItem.where() = offers.distinct().joinToString(" · ") { it.name+" ("+it.label+")" }
    .ifEmpty { if (provider=="Netflix") "Netflix" else tr(R.string.msg_sem_oferta_regional_confirmada_562) }

internal class Market(ctx:Context, private val request:suspend(String,String)->JSONObject=Library::query):SQLiteOpenHelper(ctx,"tvai-cache.db",null,1) {
    override fun onCreate(db:SQLiteDatabase) { db.execSQL("CREATE TABLE cache(k TEXT PRIMARY KEY, ts INTEGER, payload TEXT)") }
    override fun onUpgrade(db:SQLiteDatabase,a:Int,b:Int) = Unit
    fun clearCache() = writableDatabase.delete("cache",null,null)
    private val slots=Semaphore(4)
    private suspend fun get(cfg:LibraryConfig,path:String,vararg fields:Pair<String,String>):JSONObject {
        require(cfg.valid() && cfg.base.trimEnd('/')==Library.TMDB_BASE)
        val builder=(Library.TMDB_BASE+"/"+path).toHttpUrl().newBuilder()
            .addQueryParameter("language",Language.tag)
        fields.forEach { if(it.second.isNotEmpty()) builder.addQueryParameter(it.first,it.second) }
        val url=builder.build().toString()
        val key=MessageDigest.getInstance("SHA-256").digest((cfg.country+url).toByteArray()).joinToString("") { "%02x".format(it) }
        val now=System.currentTimeMillis()
        readableDatabase.rawQuery("SELECT ts,payload FROM cache WHERE k=?",arrayOf(key)).use {
            if(it.moveToFirst() && now-it.getLong(0) in 0L until 86400000L) return JSONObject(it.getString(1))
        }
        val json=slots.withPermit { request(url,cfg.token) }
        val data=json.toString()
        if(data.length<300000) {
            writableDatabase.execSQL("INSERT OR REPLACE INTO cache VALUES(?,?,?)",arrayOf<Any>(key,now,data))
            writableDatabase.execSQL("DELETE FROM cache WHERE ts < ? OR k IN (SELECT k FROM cache ORDER BY ts DESC LIMIT -1 OFFSET 180)",arrayOf(now-86400000L))
        }
        return json
    }
    suspend fun search(cfg:LibraryConfig,query:String,pref:Viewing,discover:Boolean=false,page:Int=1):List<LibraryItem> = coroutineScope {
        val region=cfg.country
        val normalized=plain(query)
        val type=Filters(query).kind
        val candidates = if(!discover) {
            rows(get(cfg,"search/multi","query" to query,"include_adult" to "false","page" to page.toString()))
                .map { it.optString("media_type") to it }
        } else listOf("movie","tv").filter { type.isBlank() || it==type }.map { kind -> async {
            val genre=Library.genreNames.entries.firstOrNull { plain(it.value) in normalized }?.key
            val wanted=Streaming.find(query)
            val providers=if(wanted==null) pref.subs else platforms.filterValues { Streaming.find(it)==wanted }.keys
            rows(get(cfg,"discover/"+kind,"watch_region" to region,"with_watch_providers" to providers.joinToString("|"),
                "with_watch_monetization_types" to if ("gratis" in normalized) "free|ads" else "flatrate|free|ads",
                "with_genres" to (genre?.toString()?:""),"page" to page.toString(),"include_adult" to "false",
                "with_original_language" to pref.languages.singleOrNull().orEmpty(),
                "with_runtime.lte" to pref.minutes.takeIf{it>0}?.toString().orEmpty())).map { kind to it }
        } }.awaitAll().flatten()
        candidates.filter { it.first in setOf("movie","tv") && it.second.optInt("id")>0 && !it.second.optBoolean("adult") }
            .groupBy { it.first }.values.flatMap { it.take(if(discover) 7 else 5) }.map { (kind,row) -> async {
                val id=row.getInt("id")
                val detail=get(cfg,"$kind/$id","append_to_response" to "videos,watch/providers","include_video_language" to "pt,en,null")
                require(detail.getInt("id")==id)
                val json=Library.mapItem(Library.Candidate(kind,id,row),detail)
                val item=Library.decode(JSONObject().put("country",region).put("updatedAt",System.currentTimeMillis())
                    .put("items",JSONArray().put(json)),region).items.single()
                val prov=detail.optJSONObject("watch/providers") ?: get(cfg,"$kind/$id/watch/providers")
                val list=offers(prov,region)
                item.copy(offers=list,provider=list.firstOrNull()?.name.orEmpty(),language=row.optString("original_language"),
                    seasons=detail.optInt("number_of_seasons").coerceIn(0,200))
            } }.awaitAll()
    }
    suspend fun season(cfg:LibraryConfig,item:LibraryItem,season:Int):List<Event> {
        require(item.id.matches(Regex("tv:[0-9]+")) && season in 1..item.seasons)
        val path="tv/"+item.id.substringAfter(':')+"/season/"+season
        val data=get(cfg,path)
        val episodes=data.getJSONArray("episodes")
        return List(episodes.length()) { episodes.getJSONObject(it) }.filter { it.optInt("episode_number")>0 }
            .map { Event(item.title,0,season,it.getInt("episode_number"),it.optString("name"),it.optString("overview").take(550)) }
    }
    companion object {
        private fun rows(json:JSONObject) = json.getJSONArray("results").let { a -> List(a.length()){a.getJSONObject(it)} }
        fun offers(json:JSONObject,country:String):List<Offer> {
            val group=json.optJSONObject("results")?.optJSONObject(country) ?: return emptyList()
            return listOf("flatrate","free","ads","rent","buy").flatMap { kind ->
                val rows=group.optJSONArray(kind) ?: return@flatMap emptyList()
                List(rows.length()) { rows.getJSONObject(it) }.mapNotNull {
                    val id=it.optInt("provider_id")
                    val name=it.optString("provider_name").take(70)
                    if(id<=0 || name.isBlank()) null else Offer(id,name,kind)
                }
            }.distinct()
        }
    }
}
