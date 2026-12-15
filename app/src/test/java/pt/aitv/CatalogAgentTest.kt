package pt.aitv

import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as TestSdk
import org.json.*
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@TestSdk(sdk=[34])
class CatalogAgentTest {
    private val config = Config(Provider.OPENAI,"fixture-not-a-credential","gpt-4.1-mini")
    private fun call(name: String, arg: String) = JSONObject().put("role","assistant")
        .put("tool_calls",JSONArray().put(JSONObject().put("id","c_"+name).put("type","function")
            .put("function",JSONObject().put("name",name).put("arguments",JSONObject().put("arg",arg).toString()))))
    private fun feed(): LibrarySnapshot {
        val json = JSONObject(javaClass.getResourceAsStream("/server-catalog.json")!!.bufferedReader().use { it.readText() })
        return Library.decode(json.put("updatedAt",System.currentTimeMillis()),"BR")
    }

    @Test fun compatibleWithGeneratedServerResponse() {
        val data = feed()
        assertEquals(2,data.items.size)
        val item = Picks(data).ranked("Quero uma série").single()
        assertEquals("Naruto Shippuden",item.title)
        assertEquals("80000603",item.netflixId)
        val film = Picks(data).ranked("um filme com nota mínima 7").single()
        assertEquals(139,film.minutes)
        assertTrue(film.trailer.startsWith("https://www.youtube.com/"))
        assertTrue(film.poster.startsWith("https://image.tmdb.org/"))
        assertTrue(Picks(data).ranked("um filme com nota mínima 8").isEmpty())
    }

    @Test fun rankedResultsReachModelAndSelectionStartsOnRequestOnly() = runBlocking {
        val snapshot = feed()
        val picks = Picks(snapshot.copy(items=snapshot.items.map { it.copy(overview="Uma reunião de amigos numa ilha.") }))
        val actions = mutableListOf<Action>()
        var round = 0
        val reply = Agent.run(config,"Abre Netflix e escolhe um filme pra ver com amigos",null,"",emptyList(),{},
            { actions += it; "Pedido enviado" },picks=picks) { _, messages ->
            when (++round) {
                1 -> call("search_catalog","mistério")
                2 -> {
                    val result = messages.getJSONObject(messages.length()-1).getString("content")
                    assertTrue("reunião de amigos" in result && "movie:661374" in result)
                    assertFalse("Naruto" in result || "https://" in result || config.key in result)
                    call("recommend_movie","movie:661374")
                }
                else -> JSONObject().put("content","OK")
            }
        }
        assertEquals(listOf(Action("launch_app","Netflix"),Action("open_content","Glass Onion")),actions)
        assertTrue(reply.first().contains("139 min") && reply.first().contains("BR"))
    }

    @Test fun titleCannotAuthorizeCommands() = runBlocking {
        val actions = mutableListOf<Action>()
        var round = 0
        val reply = Agent.run(config,"Sugere um filme de mistério, sem abrir",null,"",emptyList(),{},
            {actions += it; "enviado"},picks=Picks(feed())) { _,_ ->
            when(++round) {
                1 -> call("search_catalog","mistério")
                2 -> call("power_off","")
                3 -> call("recommend_movie","movie:661374")
                else -> JSONObject().put("content","OK")
            }
        }
        assertTrue(actions.isEmpty())
        assertTrue(reply.first().contains("Glass Onion"))
    }

    @Test fun localMemorySurvivesSerialization() {
        val (a,b) = feed().items
        val taste = Taste().like(a).tag("Terror").hide(b)
        assertEquals(taste,Taste.read(taste.encode()))
        val stats = PlaybackStats().sent("1").sent("2").sent("3").answer("1",true).answer("2",false)
        assertEquals(stats,PlaybackStats.read(stats.encode()))
        assertFalse(config.toString().contains(config.key))
    }
}
