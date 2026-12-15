package pt.aitv

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

data class LibraryItem(
    val id: String, val kind: String, val title: String, val originalTitle: String = "",
    val overview: String = "", val year: Int = 0, val rating: Double = 0.0, val minutes: Int = 0,
    val genres: List<String> = emptyList(), val poster: String = "", val trailer: String = "",
    val netflixId: String = "", val provider: String = "Netflix",val offers:List<Offer> = emptyList(),val language:String="",val seasons:Int=0
)

data class LibrarySnapshot(val country: String, val updatedAt: Long = 0, val items: List<LibraryItem> = emptyList())

data class LibraryConfig(val country: String = "BR", val base: String = "", val token: String = "") {
    internal fun countryValid() = country in Locale.getISOCountries()

    fun valid(): Boolean {
        if (!countryValid() || base.length !in 1..512 || token.length !in 1..4096 ||
            token.any { it.code !in 33..126 } || base.any { it.isWhitespace() || it == '\\' }) return false
        val parsed = base.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty() ||
            parsed.query != null || parsed.fragment != null) return false
        return if (parsed.host == "api.themoviedb.org") base.trimEnd('/') == Library.TMDB_BASE
            else parsed.encodedPath.trimEnd('/').endsWith("/v1")
    }

    override fun toString() = "LibraryConfig(country=$country, configured=${valid()})"
}

private class LibraryFailure(message: String, val status: Int = 0) : IOException(message)

object Library {
    const val TMDB_BASE = "https://api.themoviedb.org/3"
    private const val KEY = "catalog-config"
    private const val JOB_ID = 40987
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_ROWS = 500
    private const val DAY = 86_400_000L
    private val lock = Mutex()
    private val http = OkHttpClient.Builder()
        .connectTimeout(7,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS)
        .callTimeout(35,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()

    private fun cache(context: Context) = AtomicFile(File(context.noBackupFilesDir,"catalog-v1.json"))

    fun config(context: Context): LibraryConfig = runCatching {
        val stored = JSONObject(Vault(context).get(KEY))
        LibraryConfig(stored.getString("country"),stored.getString("base"),stored.getString("token"))
            .takeIf { it.countryValid() } ?: LibraryConfig()
    }.getOrDefault(LibraryConfig())

    @Synchronized fun save(context: Context, config: LibraryConfig) {
        require(config.valid() || (config.countryValid() && config.base.isEmpty() && config.token.isEmpty())) {
            "Verifique o país, o endereço HTTPS e o token de acesso."
        }
        try {
            if (config != this.config(context)) {
                cache(context).delete()
                Vault(context).put(KEY,JSONObject().put("country",config.country)
                    .put("base",config.base).put("token",config.token).toString())
            }
        } catch (_: Exception) {
            throw LibraryFailure("Não foi possível guardar a configuração com segurança.")
        }
        schedule(context)
    }

    // Idempotent. Do not postpone the periodic job each time the app opens.
    @Synchronized fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (!config(context).valid()) {
            jobs.cancel(JOB_ID)
            return
        }
        if (jobs.getPendingJob(JOB_ID) != null) return
        if (jobs.schedule(dailyJob(context)) != JobScheduler.RESULT_SUCCESS)
            throw LibraryFailure("O Android não autorizou a atualização diária.")
    }

    internal fun dailyJob(context: Context): JobInfo =
        JobInfo.Builder(JOB_ID, ComponentName(context,LibraryJob::class.java))
            .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(DAY,DAY/12).build()

    @Synchronized fun read(context: Context): LibrarySnapshot {
        val cfg = config(context)
        return if (!cfg.valid()) LibrarySnapshot(cfg.country) else readCache(cache(context),cfg.country)
    }

    internal fun readCache(file: AtomicFile, country: String): LibrarySnapshot =
        runCatching {
            val raw = file.openRead().use {
                check(it.channel.size() in 1L..MAX_BYTES.toLong())
                it.readBytes().decodeToString()
            }
            decode(JSONObject(raw),country)
        }.getOrDefault(LibrarySnapshot(country))

    // An in-flight job must never replace a newly selected country's cache.
    @Synchronized private fun commit(context: Context, cfg: LibraryConfig, data: LibrarySnapshot) {
        if (config(context) != cfg) throw LibraryFailure("A configuração mudou. Atualize novamente.")
        writeCache(cache(context),data)
    }

    internal fun writeCache(file: AtomicFile, data: LibrarySnapshot) {
        val previous = readCache(file,data.country)
        if (data.updatedAt < previous.updatedAt)
            throw LibraryFailure("O servidor devolveu uma versão antiga. Mantive a última atualização.")
        val bytes = encode(data).toString().toByteArray()
        require(bytes.size <= MAX_BYTES)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (_: Exception) {
            file.failWrite(stream)
            throw LibraryFailure("Não consegui guardar o catálogo no dispositivo.")
        }
    }

    suspend fun sync(context: Context): LibrarySnapshot = withContext(Dispatchers.IO) {
        lock.withLock {
            val cfg = config(context)
            val snapshot = download(cfg,http)
            ensureActive()
            try { commit(context,cfg,snapshot) }
            catch (e: LibraryFailure) { throw e }
            catch (_: Exception) { throw LibraryFailure("Não consegui guardar o catálogo no dispositivo.") }
            snapshot
        }
    }

    internal suspend fun download(cfg: LibraryConfig, client: OkHttpClient): LibrarySnapshot {
        if (!cfg.valid()) throw LibraryFailure("Configure o país, o servidor e o token do catálogo.")
        return try {
            val base = cfg.base.trimEnd('/')
            if (base == TMDB_BASE) direct(cfg,client)
            else decode(fetch("$base/catalog?country=${cfg.country}",cfg.token,client),cfg.country)
        } catch (e: CancellationException) { throw e }
        catch (e: LibraryFailure) { throw e }
        catch (_: javax.net.ssl.SSLException) { throw LibraryFailure("Falhou a ligação segura ao catálogo.") }
        catch (_: IOException) { throw LibraryFailure("Não consegui contactar o catálogo. Verifique a rede e o endereço.") }
        catch (_: Exception) { throw LibraryFailure("O catálogo recebido é inválido ou de outro país.") }
    }

    internal suspend fun query(url:String,token:String) = fetch(url,token,http)
    private suspend fun fetch(url: String, token: String, client: OkHttpClient): JSONObject {
        val req = Request.Builder().url(url).header("Authorization","Bearer $token")
            .header("Accept","application/json").build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(req)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object: Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            if (!it.isSuccessful) throw LibraryFailure(when(it.code) {
                                401,403 -> "O catálogo recusou o token. Verifique a autorização."
                                429 -> "Limite de consultas ao catálogo atingido. Tente mais tarde."
                                400,404,422 -> "Verifique o país e o endereço do catálogo."
                                else -> "Catálogo indisponível (HTTP ${it.code})."
                            },it.code)
                            val body = it.peekBody(MAX_BYTES + 1L)
                            require(body.contentLength() <= MAX_BYTES)
                            JSONObject(body.string())
                        }
                    })
                }
            })
        }
    }

    private val posterUrl = Regex("""https://image\.tmdb\.org/t/p/w(?:92|154|185|342|500|780)/[A-Za-z0-9_-]{1,120}\.(?:jpg|jpeg|png|webp)""")
    private val trailerUrl = Regex("""https://www\.youtube\.com/watch\?v=[a-zA-Z0-9_-]{11}""")
    private val netflixId = Regex("""[0-9]{6,10}""")
    private val tmdbId = Regex("""(?:movie|tv):[1-9][0-9]{0,11}""")
    private fun JSONObject.text(key: String, limit: Int) = (opt(key) as? String).orEmpty().trim()
        .filter { it >= ' ' && it != '\u007f' }.take(limit)

    internal fun decode(source: JSONObject, country: String): LibrarySnapshot {
        val stamp = source.getLong("updatedAt")
        require(source.getString("country") == country && stamp in 946684800000L..System.currentTimeMillis()+DAY)
        val rows = source.getJSONArray("items")
        require(rows.length() <= MAX_ROWS)
        val items = List(rows.length()) { index ->
            val item = rows.getJSONObject(index)
            val id = item.getString("id")
            val kind = item.getString("kind")
            val title = item.text("title",180)
            require(tmdbId.matches(id) && id.substringBefore(':') == kind && title.isNotEmpty())
            require(item.getString("provider") == "Netflix")
            val tags = item.optJSONArray("genres") ?: JSONArray()
            LibraryItem(id,kind,title,item.text("originalTitle",180),item.text("overview",1600),
                item.optInt("year").takeIf { it in 1870..2200 } ?: 0,
                item.optDouble("rating",0.0).takeIf { it in 0.0..10.0 } ?: 0.0,
                item.optInt("minutes").takeIf { it in 1..1440 } ?: 0,
                List(minOf(tags.length(),16)) { (tags.opt(it) as? String).orEmpty().trim().take(50) }
                    .filter(String::isNotBlank).distinct(),
                item.optString("poster","").takeIf(posterUrl::matches).orEmpty(),
                item.optString("trailer","").takeIf(trailerUrl::matches).orEmpty(),
                item.optString("netflixId","").takeIf(netflixId::matches).orEmpty())
        }
        return LibrarySnapshot(country,stamp,items.distinctBy { it.id })
    }

    internal fun encode(data: LibrarySnapshot) = JSONObject().put("country",data.country)
        .put("updatedAt",data.updatedAt).put("items",JSONArray(data.items.map {
            JSONObject().put("id",it.id).put("kind",it.kind).put("title",it.title)
                .put("originalTitle",it.originalTitle).put("overview",it.overview)
                .put("year",it.year).put("rating",it.rating).put("minutes",it.minutes)
                .put("genres",JSONArray(it.genres)).put("poster",it.poster)
                .put("trailer",it.trailer).put("netflixId",it.netflixId).put("provider",it.provider)
        }))

    // Same vetted cross-service links as server/links.tsv. Check both TMDB ID and year.
    private val knownLinks = mapOf(
        "movie:398978:2019" to "80175798",
        "movie:405774:2018" to "80196789",
        "movie:426426:2018" to "80240715",
        "movie:492188:2019" to "80223779",
        "movie:497582:2020" to "81277950",
        "movie:501929:2021" to "81399614",
        "movie:508965:2019" to "80183187",
        "movie:509967:2019" to "81001887",
        "movie:512195:2021" to "81161626",
        "movie:545609:2020" to "80230399",
        "movie:646097:2024" to "81157729",
        "movie:646380:2021" to "81252357",
        "movie:661374:2022" to "81458416",
        "movie:696806:2022" to "81309354",
        "movie:762975:2022" to "81043665",
        "movie:803796:2025" to "81498621",
        "movie:906126:2023" to "81268316",
        "tv:119051:2022" to "81231974",
        "tv:1396:2008" to "70143836",
        "tv:31910:2007" to "80000603",
        "tv:3796:2001" to "70153385",
        "tv:46260:2002" to "70205012",
        "tv:60625:2013" to "80014749",
        "tv:63174:2016" to "80057918",
        "tv:65494:2016" to "80025678",
        "tv:66732:2016" to "80057281",
        "tv:69050:2017" to "80133311",
        "tv:70523:2017" to "80100172",
        "tv:71912:2019" to "80189685",
        "tv:75006:2019" to "80186863",
        "tv:77169:2018" to "81002370",
        "tv:79242:2018" to "80223989",
        "tv:86423:2020" to "80241239",
        "tv:87739:2020" to "80234304",
        "tv:89641:2019" to "80168068",
        "tv:93405:2021" to "81040344"
    )

    internal val genreNames = mapOf(
        28 to "Ação", 12 to "Aventura", 16 to "Animação", 35 to "Comédia", 80 to "Crime",
        99 to "Documentário", 18 to "Drama", 10751 to "Família", 14 to "Fantasia", 36 to "História",
        27 to "Terror", 10402 to "Música", 9648 to "Mistério", 10749 to "Romance", 878 to "Ficção científica",
        10770 to "Telefilme", 53 to "Suspense", 10752 to "Guerra", 37 to "Faroeste",
        10759 to "Ação e aventura", 10762 to "Infantil", 10763 to "Notícias", 10764 to "Reality",
        10765 to "Ficção científica e fantasia", 10766 to "Novela", 10767 to "Talk show", 10768 to "Guerra e política"
    )

    internal data class Candidate(val kind: String, val id: Int, val summary: JSONObject)

    // One discover page per kind, bounded concurrency and optional details. A failed
    // discover request aborts the whole snapshot, preserving the previous version.
    private suspend fun direct(cfg: LibraryConfig, client: OkHttpClient): LibrarySnapshot = coroutineScope {
        val language = when (cfg.country) {
            "BR" -> "pt-BR"
            "PT" -> "pt-PT"
            else -> "en-US"
        }
        val candidates = listOf("movie","tv").map { kind ->
            async {
                val url = "$TMDB_BASE/discover/$kind?language=$language&watch_region=${cfg.country}" +
                    "&with_watch_providers=8&with_watch_monetization_types=flatrate" +
                    "&include_adult=false&sort_by=popularity.desc&page=1"
                val rows = fetch(url,cfg.token,client).getJSONArray("results")
                List(minOf(20,rows.length())) { rows.getJSONObject(it) }
                    .filter { !it.optBoolean("adult") && it.optInt("id") > 0 }
                    .map { Candidate(kind,it.getInt("id"),it) }
            }
        }.awaitAll().flatten().distinctBy { it.kind to it.id }
        val semaphore = Semaphore(4)
        val items = candidates.map { info ->
            async {
                val path = "$TMDB_BASE/${info.kind}/${info.id}?language=$language" +
                    "&append_to_response=videos&include_video_language=pt,en,null"
                val details = withTimeoutOrNull(20_000L) {
                    semaphore.withPermit {
                        try {
                            // Limit bursts even with very low network latency.
                            delay(180)
                            fetch(path,cfg.token,client).takeIf { it.optInt("id") == info.id }
                        } catch (e: CancellationException) { throw e }
                        catch (e: LibraryFailure) {
                            if (e.status in setOf(401,403,429)) throw e
                            null
                        }
                        catch (_: Exception) { null }
                    }
                }
                if (details?.optBoolean("adult") == true) null else mapItem(info,details ?: JSONObject())
            }
        }.awaitAll().filterNotNull()
        // Normalize optional fields and URLs through the same parser as the server response.
        decode(JSONObject().put("country",cfg.country).put("updatedAt",System.currentTimeMillis())
            .put("items",JSONArray(items)),cfg.country)
    }

    internal fun mapItem(info: Candidate, details: JSONObject): JSONObject {
        val row = info.summary
        val movie = info.kind == "movie"
        val titleField = if (movie) "title" else "name"
        val original = row.text("original_$titleField",180)
        val title = row.text(titleField,180).ifBlank { original }
        val year = row.text(if (movie) "release_date" else "first_air_date",4).toIntOrNull() ?: 0
        val length = if (movie) details.optInt("runtime")
            else details.optJSONArray("episode_run_time")?.optInt(0)?.takeIf { it > 0 }
                ?: details.optJSONObject("last_episode_to_air")?.optInt("runtime") ?: 0
        val genreIds = row.optJSONArray("genre_ids") ?: JSONArray()
        val genres = List(minOf(16,genreIds.length())) { genreNames[genreIds.optInt(it)] }.filterNotNull()
        val videos = details.optJSONObject("videos")?.optJSONArray("results") ?: JSONArray()
        val clip = List(minOf(videos.length(),128)) { videos.optJSONObject(it) }.filterNotNull()
            .filter { it.optString("site") == "YouTube" && it.optString("type") == "Trailer" &&
                it.optString("key").matches(Regex("[a-zA-Z0-9_-]{11}")) }
            .maxByOrNull { (if (it.optBoolean("official")) 2 else 0) +
                (if (it.optString("iso_639_1") == "pt") 1 else 0) }
        val trailer = clip?.optString("key")?.let { "https://www.youtube.com/watch?v=$it" }.orEmpty()
        val id = "${info.kind}:${info.id}"
        return JSONObject().put("id",id).put("kind",info.kind).put("title",title).put("originalTitle",original)
            .put("overview",row.text("overview",1600)).put("year",year)
            .put("rating",row.optDouble("vote_average",0.0)).put("minutes",length).put("genres",JSONArray(genres))
            .put("poster","https://image.tmdb.org/t/p/w342" + row.text("poster_path",130))
            .put("trailer",trailer).put("provider","Netflix").put("netflixId",knownLinks["$id:$year"].orEmpty())
    }
}

class LibraryJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = scope.launch {
            try { Library.sync(applicationContext) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Keep the last snapshot and retry next period. */ }
            if (isActive) jobFinished(params,false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

