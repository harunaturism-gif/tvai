package pt.aitv

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as TestSdk

@RunWith(RobolectricTestRunner::class)
@TestSdk(sdk=[34])
class AgentTest {
    @Test fun quota() = assertTrue(Agent.apiReason(429,"""{"error":{"code":"insufficient_quota"}}""").contains("Quota"))
    @Test fun keyError() = assertTrue(Agent.apiReason(401,"").contains("Chave"))
    private val fake = Config(Provider.CUSTOM, "test-only", "test-model", "https://example.invalid/v1")
    private fun call(name: String, arg: String = "") = JSONObject().put("role","assistant")
        .put("tool_calls",JSONArray().put(JSONObject().put("id","c1").put("type","function")
            .put("function",JSONObject().put("name",name).put("arguments",JSONObject().put("arg",arg).toString()))))

    @Test fun toolResultsAreFedBack() = runBlocking {
        var step = 0
        val replies = Agent.run(fake,"Utiliza o volume que leres",null,"",emptyList(),{},
            { if (it.op == "get_volume") "18" else "Pedido: ${it.arg}" }) { _,m ->
            when (++step) {
                1 -> call("get_volume")
                2 -> {
                    val previous = m.getJSONObject(m.length()-1)
                    assertEquals("tool",previous.getString("role"))
                    val value = previous.getString("content").toInt()
                    call("set_volume",(value-2).toString())
                }
                else -> JSONObject().put("content","sucesso sem provas")
            }
        }
        assertEquals(3,step)
        assertEquals(listOf("18","Pedido: 16"),replies)
    }
    @Test fun failureDoesNotRepeat() = runBlocking {
        var count = 0
        Agent.run(fake,"Pausa",null,"",emptyList(),{},{ count++; "enviado" }) { _,_ ->
            if (count == 0) call("pause") else error("offline")
        }
        assertEquals(1,count)
    }
    @Test fun offlineFallback() = runBlocking {
        val actions = mutableListOf<Action>()
        Agent.run(fake,"Mete o volume a 20.",null,"",emptyList(),{},{ actions += it; "ok" }) { _,_ -> error("offline") }
        assertEquals(listOf(Action("set_volume",20)),actions)
    }
    @Test fun noInsecureEndpoint() {
        assertTrue(fake.valid())
        assertFalse(fake.copy(base="http://example.invalid").valid())
        assertFalse(fake.copy(base="https://foo@example.invalid/v1").valid())
    }
    @Test fun alarmPersistsAndCancels() {
        val c = ApplicationProvider.getApplicationContext<Application>()
        val first = Shutdown(c)
        first.schedule(Tv("TV","192.168.10.1","test"),30)
        val second = Shutdown(c)
        assertTrue(second.read().at > System.currentTimeMillis())
        assertEquals("test",second.targetId())
        assertEquals("Temporizador cancelado.",second.cancel())
        assertEquals(0L,first.read().at)
    }
}
