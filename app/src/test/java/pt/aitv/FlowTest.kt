package pt.aitv

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as TestSdk

/** Simulates the network edges, preserving the HTTP payload, agent,
 * executor, protobuf codec and asynchronous TV feedback. No API credentials. */
@RunWith(RobolectricTestRunner::class)
@TestSdk(sdk=[34])
class FlowTest {
    private val config = Config(Provider.OPENAI,"fixture-not-a-credential","gpt-4.1-mini")
    private val tv = Tv("Test","192.168.10.2","test")
    private val links = mutableListOf<String>()
    private val keys = mutableListOf<Int>()
    private val liveState = MutableStateFlow(TvState())
    private var volume = 17
    private lateinit var wire: RemoteV2
    private fun feed(n: Int, bytes: ByteArray) {
        wire.receive(Packet(proto(n to bytes)))
        liveState.value = wire.state
    }
    private fun executor(): Executor {
        wire = RemoteV2 { packet ->
            val p = Packet(packet)
            p.sub(90)?.let {
                links += it.text(1)
                feed(20,proto(1 to proto(12 to Streaming.NETFLIX.pkg)))
            }
            p.sub(10)?.let {
                val k = it.int(1)
                keys += k
                if (k in 24..25) {
                    volume += if (k == 24) 1 else -1
                    feed(50,proto(6 to 100,7 to volume))
                }
            }
        }
        feed(1,proto(1 to 615))
        feed(40,proto(1 to 1))
        feed(50,proto(6 to 100,7 to volume))
        val session = object : ActiveTv {
            override val tv = this@FlowTest.tv
            override val state get() = wire.state
            override val remote get() = wire
        }
        val link = object : TvLink {
            override val live = liveState
            override suspend fun connect(tv: Tv) = session
        }
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        return Executor(tv,link,Shutdown(ctx),{1},{false},{false},null,"")
    }

    private fun function(name: String, parameters: JSONObject) =
        JSONObject().put("id","call_$name").put("type","function")
            .put("function",JSONObject().put("name",name).put("arguments",parameters.toString()))

    private fun mock(code: Int = 200, handler: (JSONObject) -> JSONObject): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val payload = JSONObject(buffer.readUtf8())
            val data = handler(payload)
            Response.Builder().code(code).request(request).protocol(Protocol.HTTP_1_1)
                .message("test").body(data.toString().toResponseBody("application/json".toMediaType())).build()
        }.build()

    @Test fun modelSelectsMovieWithVolume() = runBlocking {
        val executor = executor()
        val requests = mutableListOf<JSONObject>()
        val client = mock { payload ->
            requests += payload
            val calls = JSONArray()
            if (requests.size == 1) {
                calls.put(function("recommend_movie", JSONObject().put("arg","Enola Holmes").put("start",true)))
                calls.put(function("set_volume", JSONObject().put("arg","15")))
            }
            val msg = JSONObject().put("role","assistant").put("tool_calls",calls)
                .put("content",if (calls.length() == 0) "false evidence" else JSONObject.NULL)
            JSONObject().put("choices",JSONArray().put(JSONObject().put("message",msg)))
        }
        val reply = Agent.run(config,"abre a Netflix, escolhe um filme maneiro pra mim e põe o volume em 15",null,"",emptyList(),{},
            executor::run,{executor.title=it}) { c,m -> Agent.request(c,m,client) }
        assertEquals(2,requests.size)
        val schema = requests.first().getJSONArray("tools").toString()
        assertTrue(schema.contains("recommend_movie") && schema.contains("open_episode"))
        assertTrue(requests.last().getJSONArray("messages").toString().contains("call_set_volume"))
        assertEquals(listOf("netflix://","https://www.netflix.com/title/81277950?source=30"),links)
        assertEquals("Enola Holmes",executor.title)
        assertEquals(15,volume)
        assertEquals(2,keys.count { it == 25 })
        assertTrue(reply.any { "Volume 15 confirmado" in it })
        assertFalse(reply.any { "false evidence" in it })
    }
    @Test fun apiOfflineExactAsumaAndNoBlindPlay() = runBlocking {
        val executor = executor()
        val client = mock(429) { JSONObject("""{"error":{"code":"insufficient_quota"}}""") }
        val reply = Agent.run(config,"Qual episódio o Asuma luta e morre? Naruto",null,"",emptyList(),{},
            executor::run,{executor.title=it}) { c,m -> Agent.request(c,m,client) }
        assertTrue(reply.any { it.contains("Quota") })
        assertTrue(reply.any { it.contains("Últimas palavras") && it.contains("por confirmar") })
        assertEquals(listOf("netflix://","https://www.netflix.com/watch/80022541?source=30"),links)
        assertTrue(keys.isEmpty())
        assertEquals("Naruto Shippuden T4E9",executor.title)
    }
    @Test fun exactEpisodeFromModel() = runBlocking {
        val actions = mutableListOf<Action>()
        var round = 0
        val replies = Agent.run(config,"Quero assistir aquele episódio do piloto de Breaking Bad",null,"",emptyList(),{},
            { actions += it; "Ligação enviada." }) { _,_ ->
            val tools = JSONArray()
            if (round++ == 0) tools.put(function("open_episode",JSONObject().put("arg","Breaking Bad")
                .put("season",1).put("episode",1).put("start",true)))
            JSONObject().put("tool_calls",tools)
        }
        assertEquals(listOf(Action("launch_app","Netflix"),Action("open_content","Breaking Bad T1E1")),actions)
        assertTrue(replies.first().contains("Piloto"))
    }
    @Test fun currentEpisodeNotSearchEvenIfModelMisreads() = runBlocking {
        val executor = executor()
        var round = 0
        Agent.run(config,"da play no episódio pra mim",Streaming.NETFLIX,"",emptyList(),{},executor::run) { _,_ ->
            val calls = JSONArray()
            if (round++ == 0) calls.put(function("search_content",JSONObject().put("arg","no episódio pra mim")))
            JSONObject().put("tool_calls",calls)
        }
        assertEquals(listOf(126),keys)
        assertTrue(links.isEmpty())
    }
}
