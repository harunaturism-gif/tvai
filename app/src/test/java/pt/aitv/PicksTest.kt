package pt.aitv

import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking

class PicksTest {
    init { JvmStrings.load() }
    @Test fun strictFiltersOffline() {
        val picks = Picks()
        assertEquals(37,picks.items.size)
        val rows = picks.ranked("Me indica um filme de ação com menos de duas horas, sem comédia")
        assertTrue(rows.isNotEmpty())
        assertEquals("Resgate",rows.first().title)
        assertTrue(rows.all { it.kind == "movie" && it.minutes in 1..119 && "Comédia" !in it.genres })
        assertTrue(picks.ranked("Um filme com nota mínima 8").isEmpty())
        assertTrue(picks.ranked("Quero uma série de ação").all { it.kind == "tv" })
    }
    @Test fun signalsAcrossFeeds() {
        val f = Picks().find("Bird Box")!!
        val taste = Taste().like(f)
        assertEquals(f,Picks(taste=taste).ranked("escolhe um filme").first())
        val same = f.copy(id="movie:405774")
        val picks = Picks(LibrarySnapshot("BR",100L,listOf(same)),taste.hide(f))
        assertTrue(picks.ranked("terror").isEmpty())
        assertEquals("https://www.netflix.com/title/80196789?source=30",picks.directLink(same.title))
        assertFalse(picks.directLink("filme qualquer") != null)
    }
    @Test fun eventGoesToExactVideo() = runBlocking {
        val actions = mutableListOf<Action>()
        Agent.run(Config(),"Abre o episódio em que a Wandinha dança no baile",Streaming.NETFLIX,"",emptyList(),{},
            { actions += it; "ok" })
        assertEquals(listOf(Action("open_content","Wandinha T1E4")),actions)
        assertNull(MediaRequest("O episódio em que Asuma não morre","").exact())
    }
    @Test fun certaintyRequiresFeedback() {
        val stats = PlaybackStats().sent("a").sent("b").sent("c")
        assertNull(stats.rate)
        val half = stats.answer("a",true).answer("b",false)
        assertEquals(50,half.rate)
        assertEquals(100,half.answer("b",true).rate)
        assertEquals(2,half.responded)
        assertEquals(3,half.total)
        assertEquals(half,half.answer("invalid",true))
        assertEquals(200,(0..300).fold(stats) { acc,n -> acc.sent(n.toString()) }.total)
    }
    @Test fun explicitTasteAffectsChoice() = runBlocking {
        var title = ""
        val picks = Picks(taste=Taste().tag("Romance"))
        Agent.run(Config(),"Me recomenda um filme",null,"",emptyList(),{},{ fail("should not play"); "" },
            remember={title=it},picks=picks)
        assertTrue("Romance" in picks.find(title)!!.genres)
    }
}
