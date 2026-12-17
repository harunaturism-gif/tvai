package pt.aitv

import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking

class RecommendationTest {
    init { JvmStrings.load() }
    @Test fun catalogueIntegrity() {
        val all = Catalogue.episodes
        assertEquals(906,all.size)
        assertEquals(19,Catalogue.shows.size)
        assertEquals(all.size,all.distinctBy { it.key }.size)
        assertTrue(all.all { it.videoId.matches(Regex("[0-9]{8}")) && it.name.isNotBlank() })
    }
    @Test fun asuma() {
        val e = MediaRequest("Qual episódio o Asuma luta e morre em Naruto?", "").exact()!!
        assertEquals("Naruto Shippuden",e.series)
        assertEquals(80,e.number)
        assertEquals("Últimas palavras",e.name)
        assertEquals(e,Catalogue.resolve("Naruto Shippuden",4,9))
        assertEquals("https://www.netflix.com/watch/80022541?source=30",Streaming.NETFLIX.title(e.key))
    }
    @Test fun noGuess() {
        assertNull(Catalogue.resolve("Stranger Things",0,3))
        assertNull(Catalogue.resolve("Naruto Shippuden",0,9876))
        assertNull(Catalogue.resolve("Série sem registo",1,2))
    }
    @Test fun shorthand() {
        val ep = MediaRequest("Coloca Breaking Bad S02E03","").exact()!!
        assertEquals(2,ep.season)
        assertEquals(3,ep.episode)
        assertEquals(4,MediaRequest("E o próximo?",ep.key).exact()?.episode)
        assertEquals(ep,MediaRequest("abre o episódio 3 da temporada 2 de Breaking Bad","").exact())
    }
    @Test fun volumeRequests() {
        assertEquals(listOf(Action("adjust_volume",-3)),Planner.plan("baixa o volume em 3"))
        assertEquals(listOf(Action("set_volume",15)),Planner.plan("baixa o volume para 15"))
        assertEquals(listOf(Action("adjust_volume",-2)),Planner.plan("tá muito alto"))
        assertEquals(listOf(Action("adjust_volume",2)),Planner.plan("não consigo ouvir"))
    }
    @Test fun movieAndVolume() = runBlocking {
        val actions = mutableListOf<Action>()
        val result = Agent.run(Config(),"Abre a netflix e acha um filme maneiro pra mim e baixa o volume para 15",null,"",emptyList(),{},
            { actions += it; "enviado" })
        assertEquals(listOf("launch_app","open_content","set_volume"),actions.map { it.op })
        assertEquals("Netflix",actions.first().arg)
        assertEquals("15",actions.last().arg)
        val pick = actions[1].arg
        assertNotNull(Streaming.NETFLIX.title(pick))
        assertTrue(result.first().contains(pick))
    }
    @Test fun chooseWithoutPlayingAndFollowUp() = runBlocking {
        var title = ""
        val actions = mutableListOf<Action>()
        val run: suspend (Action) -> String = { actions += it; "ok" }
        Agent.run(Config(),"Me indica um filme de terror",null,title,emptyList(),{},run,{title=it})
        assertTrue(actions.isEmpty())
        assertEquals("Bird Box",title)
        Agent.run(Config(),"beleza, abre esse",null,title,emptyList(),{},run)
        assertEquals(Action("open_content","Bird Box"),actions.last())
        Agent.run(Config(),"sugere outro",null,title,emptyList(),{},run,{title=it})
        assertNotEquals("Bird Box",title)
    }
    @Test fun doNotPlay() = runBlocking {
        val actions = mutableListOf<Action>()
        val info = Agent.run(Config(),"Só me diz qual episódio o Asuma morre sem abrir",null,"",emptyList(),{},
            { actions += it; "enviado" })
        assertTrue(actions.isEmpty())
        assertTrue(info.first().contains("80"))
    }
    @Test fun noRandomEpisode() = runBlocking {
        val actions = mutableListOf<Action>()
        val reply = Agent.run(Config(),"Abre o episódio 3 de Stranger Things",null,"",emptyList(),{},
            { actions += it; "enviado" })
        assertTrue(actions.isEmpty())
        assertTrue(reply.first().contains("temporada"))
    }
    @Test fun asumaFollowUp() = runBlocking {
        val actions = mutableListOf<Action>()
        var remembered = ""
        val result = Agent.run(Config(),"qual episodio o asuma luta e morre (naruto)",Streaming.NETFLIX,"",emptyList(),{},
            { actions += it; "enviado" },{ remembered=it })
        assertEquals("Naruto Shippuden T4E9",remembered)
        assertEquals(listOf(Action("open_content",remembered)),actions)
        assertTrue(result.first().contains("Últimas palavras"))
        assertEquals(81,MediaRequest("agora o próximo",remembered).exact()?.number)
        assertEquals(listOf(Action("play")),Planner.plan("da play no episódio pra mim",Streaming.NETFLIX,remembered))
    }
    @Test fun retryOpensAlternateLink() = runBlocking {
        val actions = mutableListOf<Action>()
        val key = "Naruto Shippuden T4E9"
        Agent.run(Config(),"Tenta de novo",Streaming.NETFLIX,key,emptyList(),{},{ actions += it; "ok" })
        assertEquals(listOf(Action("retry_episode",key)),actions)
    }
}
