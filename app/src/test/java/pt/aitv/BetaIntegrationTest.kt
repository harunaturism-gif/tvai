package pt.aitv

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as TestSdk

@RunWith(RobolectricTestRunner::class)
@TestSdk(sdk=[34])
class BetaIntegrationTest {
    private val context get()=ApplicationProvider.getApplicationContext<Application>()
    private val tv=Tv("bedroom","192.168.10.2","paired")
    @Before fun init(){ context.getSharedPreferences("alarm",Context.MODE_PRIVATE).edit().clear().commit() }
    @Test fun alarmRestoredAndSentOnce()=runBlocking {
        val first=Shutdown(context)
        first.schedule(tv,1)
        val time=first.read().at
        assertTrue(time>0)
        val restored=Shutdown(context)
        restored.restore()
        val moved=tv.copy(host="192.168.10.12")
        var count=0
        repeat(2) {
            restored.deliver(time,listOf(moved)){ target,guard ->
                assertEquals(moved,target)
                assertTrue(guard {count++})
                "POWER enviado. Estado por confirmar."
            }
        }
        assertEquals(1,count)
        assertTrue(restored.read().note.contains("por confirmar"))
        assertEquals(0L,restored.read().at)
    }
    @Test fun alarmDisconnectAndCancel()=runBlocking {
        val alarm=Shutdown(context)
        alarm.schedule(tv,1)
        val at=alarm.read().at
        repeat(3) {alarm.deliver(at,listOf(tv)){_,_->throw java.io.IOException()}}
        assertTrue(alarm.read().note.contains("Não consegui"))
        alarm.schedule(tv,5)
        val next=alarm.read().at
        alarm.deliver(next,listOf(tv)){_,guard->
            alarm.cancel()
            assertFalse(guard {fail()})
            "Cancelado"
        }
        assertEquals(0L,alarm.read().at)
    }
    @Test fun regionalOffersAndCache()=runBlocking {
        var requests=0
        val market=Market(context){ url,_ ->
            requests++
            if("search/multi" in url) JSONObject("""{"results":[{"media_type":"tv","id":123,"name":"Sample","first_air_date":"2020-04-04"}]}""")
            else if("season/2" in url) JSONObject("""{"episodes":[{"name":"Teste","episode_number":4,"overview":"telescópio avariado"}]}""")
            else JSONObject("""{"id":123,"name":"Sample","number_of_seasons":3,"watch/providers":{"results":{"BR":{"flatrate":[{"provider_name":"Disney+","provider_id":337}],"ads":[{"provider_name":"YouTube","provider_id":192}],"free":[{"provider_name":"Test","provider_id":1}],"rent":[{"provider_name":"Prime","provider_id":119}],"buy":[{"provider_name":"Test","provider_id":1}]},"PT":{"buy":[{"provider_name":"Prime","provider_id":119}]}}}}""")
        }
        market.clearCache()
        val cfg=LibraryConfig("BR",Library.TMDB_BASE,"fixture")
        val profile=Viewing(setOf(337,119))
        val row=market.search(cfg,"Sample",profile).single()
        assertEquals(5,row.offers.size)
        assertEquals(Streaming.DISNEY,profile.target(row))
        assertEquals(null,profile.target(row,Streaming.PRIME))
        assertEquals(row,market.search(cfg,"Sample",profile).single())
        assertEquals(2,requests)
        assertEquals(null,profile.target(market.search(cfg.copy(country="PT"),"Sample",profile).single()))
        val season=market.season(cfg,row,2)
        assertEquals(4,Events.rank("telescópio",season).first().ep)
        assertNull(season.first().verified())
        market.close()
    }
    @Test fun streamingTextAndFragmentedTool() {
        val chunks=mutableListOf<String>()
        val data=okio.Buffer().writeUtf8("""
data: {"choices":[{"delta":{"content":"Olá"}}]}
data: {"choices":[{"delta":{"content":"!"},"finish_reason":"stop"}]}

""".trimStart())
        assertEquals("Olá!",readStream(data){chunks+=it}.getString("content"))
        assertEquals(listOf("Olá","Olá!"),chunks)
        val tool=okio.Buffer().writeUtf8("""
data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"x","function":{"name":"get_volume","arguments":"{"}}]}}]}
data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"}"}}]},"finish_reason":"tool_calls"}]}

""".trimStart())
        val result=readStream(tool){fail()}
        assertEquals("{}",result.getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function").getString("arguments"))
        assertTrue(runCatching { readStream(okio.Buffer().writeUtf8("data: [DONE]\n")){} }.isFailure)
    }
    @Test fun noPersonalDataInDiagnostic(){
        val d=Diagnostics(context)
        d.event("input_text",System.nanoTime(),"private string","Texto enviado para 192.168.1.1")
        d.event("launch_app",System.nanoTime(),"Nativo","",java.io.IOException("personal data"))
        val report=d.report(TvState(),Shutdown(context).read(),"Nativo")
        assertTrue("input_text" in report && "IOException" in report)
        assertFalse("192.168" in report || "private string" in report || "personal data" in report)
    }
}
