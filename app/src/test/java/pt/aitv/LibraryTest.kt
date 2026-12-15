package pt.aitv

import android.app.Application
import android.util.AtomicFile
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as TestSdk
import java.util.concurrent.ConcurrentLinkedQueue

@RunWith(RobolectricTestRunner::class)
@TestSdk(sdk=[34])
class LibraryTest {
    private val config = LibraryConfig("PT","https://catalog.example.invalid/v1","fixture-not-a-credential")
    private val stamp = 1736000000000L
    private val row = LibraryItem("movie:123","movie","Título","Original","Sinopse",2024,7.8,94,
        listOf("Mistério"),"https://image.tmdb.org/t/p/w342/demo.jpg",
        "https://www.youtube.com/watch?v=abc_123-XYZ","12345678")

    private val requests = ConcurrentLinkedQueue<Request>()
    private fun client(handler: (HttpUrl) -> Pair<Int,String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        val (status,json) = handler(request.url)
        Response.Builder().code(status).request(request).protocol(Protocol.HTTP_1_1)
            .message("test").body(json.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Test fun strictConfig() {
        assertTrue(config.valid())
        assertFalse(config.toString().contains(config.token))
        assertTrue(config.copy(base=Library.TMDB_BASE).valid())
        listOf("http://catalog.example.invalid/v1","https://host.invalid/v1?q=token","https://a@b.invalid/v1",
            "https://api.themoviedb.org/v1","https://host.invalid/proxy","https://catalog.example.invalid/v1#x")
            .forEach { assertFalse(config.copy(base=it).valid()) }
        assertFalse(config.copy(country="ZZ").valid())
        assertFalse(config.copy(token="bad\nheader").valid())
        assertFalse(config.copy(token="").valid())
    }

    @Test fun dailyScheduleIsPersistedAndNeedsNetwork() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val job = Library.dailyJob(ctx)
        assertTrue(job.isPeriodic)
        assertTrue(job.isPersisted)
        assertEquals(86_400_000L,job.intervalMillis)
        assertNotNull(job.requiredNetwork)
        assertEquals(LibraryJob::class.java.name,job.service.className)
    }

    @Test fun cachePreservesRecentDataAndIsolatesCountries() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val disk = AtomicFile(File(ctx.cacheDir,"test-catalog.json"))
        val initial = LibrarySnapshot("PT",stamp,listOf(row))
        Library.writeCache(disk,initial)
        assertEquals(initial,Library.readCache(disk,"PT"))
        val older = initial.copy(updatedAt=stamp-10000,items=emptyList())
        assertTrue(runCatching { Library.writeCache(disk,older) }.isFailure)
        assertEquals(initial,Library.readCache(disk,"PT"))
        assertEquals(LibrarySnapshot("BR"),Library.readCache(disk,"BR"))
        val newer = initial.copy(updatedAt=stamp+10000,items=listOf(row.copy(year=2025)))
        Library.writeCache(disk,newer)
        assertEquals(newer,Library.readCache(disk,"PT"))
    }

    @Test fun bearerScopedToSelectedServerAndCountry() = runBlocking {
        val expected = LibrarySnapshot("PT",stamp,listOf(row))
        val data = Library.download(config,client { 200 to Library.encode(expected).toString() })
        assertEquals(expected,data)
        assertEquals("https://catalog.example.invalid/v1/catalog?country=PT",requests.single().url.toString())
        assertEquals("Bearer "+config.token,requests.single().header("Authorization"))
        assertFalse(Library.encode(data).toString().contains(config.token))
    }

    @Test fun maliciousLinksAndInvalidNumbersStripped() {
        val bad = row.copy(poster="https://image.tmdb.org.evil.invalid/t/p/w342/demo.jpg",
            trailer=row.trailer+"&other=bad",netflixId="../1234",rating=80.0,minutes=-1)
        val result = Library.decode(Library.encode(LibrarySnapshot("PT",stamp,listOf(bad,bad))),"PT")
        assertEquals(bad.copy(poster="",trailer="",netflixId="",rating=0.0,minutes=0),result.items.single())
    }

    @Test fun incorrectCountryAndOversizedSnapshotRejected() {
        val data = LibrarySnapshot("PT",stamp,listOf(row))
        assertTrue(runCatching { Library.decode(Library.encode(data),"BR") }.isFailure)
        assertTrue(runCatching { Library.decode(Library.encode(data.copy(items=List(501) { row })),"PT") }.isFailure)
        assertTrue(runCatching { Library.decode(Library.encode(data.copy(items=listOf(row.copy(kind="tv")))),"PT") }.isFailure)
        assertTrue(runCatching { Library.decode(Library.encode(data.copy(updatedAt=0)),"PT") }.isFailure)
    }

    @Test fun errorDoesNotEchoSecrets() = runBlocking {
        for (status in listOf(401,429,500,200)) {
            val result = runCatching { Library.download(config,client { status to config.token }) }
            assertTrue(result.isFailure)
            assertFalse(result.exceptionOrNull()!!.message.orEmpty().contains(config.token))
        }
    }

    @Test fun directMovieAndSeries() = runBlocking {
        val api = client { url ->
            when (url.encodedPath) {
                "/3/discover/movie" -> 200 to """{"results":[{"id":497582,"title":"Enola Holmes","genre_ids":[12,9648],"poster_path":"/cover.jpg","release_date":"2020-09-23","vote_average":7.3},{"id":1,"adult":true}]}"""
                "/3/discover/tv" -> 200 to """{"results":[{"id":1396,"name":"Breaking Bad","first_air_date":"2008-01-20"}]}"""
                "/3/movie/497582" -> 200 to """{"id":497582,"runtime":123,"videos":{"results":[{"type":"Trailer","site":"YouTube","key":"_Abcd12345-","official":true}]}}"""
                "/3/tv/1396" -> 200 to """{"id":1396,"episode_run_time":[48]}"""
                else -> 404 to "{}"
            }
        }
        val snapshot = Library.download(config.copy(base=Library.TMDB_BASE),api)
        assertEquals("PT",snapshot.country)
        assertEquals(2,snapshot.items.size)
        assertEquals(4,requests.size)
        assertTrue(requests.all { it.url.host == "api.themoviedb.org" && it.url.queryParameter("language") == "pt-PT" })
        assertTrue(requests.filter { "/discover/" in it.url.encodedPath }.all {
            it.url.queryParameter("watch_region") == "PT" && it.url.queryParameter("with_watch_providers") == "8"
        })
        val movie = snapshot.items.first { it.kind == "movie" }
        val show = snapshot.items.first { it.kind == "tv" }
        assertEquals("81277950",movie.netflixId)
        assertEquals(123,movie.minutes)
        assertEquals("https://www.youtube.com/watch?v=_Abcd12345-",movie.trailer)
        assertEquals("https://image.tmdb.org/t/p/w342/cover.jpg",movie.poster)
        assertTrue(movie.genres.contains("Mistério"))
        assertEquals(48,show.minutes)
        assertEquals("70143836",show.netflixId)
        assertEquals(snapshot,Library.decode(JSONObject(Library.encode(snapshot).toString()),"PT"))
    }

    @Test fun unavailableDetailsKeepOverviewWithoutInventingLinks() = runBlocking {
        val api = client { url ->
            when(url.encodedPath) {
                "/3/discover/movie" -> 200 to """{"results":[{"id":497582,"title":"Título","release_date":"2011-01-01","overview":"Resumo"}]}"""
                "/3/discover/tv" -> 200 to """{"results":[]}"""
                else -> 503 to "{}"
            }
        }
        val item = Library.download(config.copy(base=Library.TMDB_BASE),api).items.single()
        assertEquals("Resumo",item.overview)
        assertEquals(0,item.minutes)
        assertEquals("",item.netflixId)
        assertEquals("",item.trailer)
    }

    @Test fun quotaStopsEnrichmentRatherThanPublishingPartialResponse() = runBlocking {
        val api = client { url ->
            when(url.encodedPath) {
                "/3/discover/movie" -> 200 to """{"results":[{"id":123,"title":"Título"}]}"""
                "/3/discover/tv" -> 200 to """{"results":[]}"""
                else -> 429 to config.token
            }
        }
        val failure = runCatching { Library.download(config.copy(base=Library.TMDB_BASE),api) }
        val reason = failure.exceptionOrNull()?.message.orEmpty()
        assertTrue("Limite" in reason)
        assertFalse(config.token in reason)
    }
}

