package pt.aitv

import org.junit.Assert.*
import org.junit.Test

class SceneIndexTest {
    init { JvmStrings.load() }
    @Test fun resolvesEventsWithoutNeedingTheEpisodeNumber() {
        val cases = listOf(
            "Qual episódio o Asuma luta e morre em Naruto?" to "Naruto Shippuden T4E9",
            "A cena em que o Will desaparece" to "Stranger Things T1E1",
            "Mostra o episódio da Max com a música da Kate Bush" to "Stranger Things T4E4",
            "Em que episódio o Walter atira a pizza para o telhado?" to "Breaking Bad T3E2",
            "Me bota no episódio em que a Wandinha dança" to "Wandinha T1E4",
            "Em que episódio há a briga na escola em Cobra Kai?" to "Cobra Kai T2E10",
            "Which episode does Rick turn into a pickle?" to "Rick and Morty T3E3",
            "What episode has the glass bridge in Squid Game?" to "Round 6 T1E7",
            "Which episode has Wednesday dancing?" to "Wandinha T1E4",
            "Quero ver a cena em que o Geralt caça o dragão" to "The Witcher T1E6",
            "Abre o episódio em que o bebé aprende xadrez" to null
        )
        cases.forEach { (query, key) ->
            assertEquals(query, key, SceneIndex.exact(query)?.key)
            if (key != null) assertEquals(query, key, SceneIndex.search(query).firstOrNull()?.first?.key)
        }
    }

    @Test fun ambiguousRequestsNeverAutoplay() {
        assertNull(SceneIndex.exact("o episódio do Asuma"))
        assertNull(SceneIndex.exact("a luta do Asuma com Hidan"))
        assertNull(SceneIndex.exact("o episódio onde Max escapa de Vecna ou o Will desaparece?"))
        assertNull(SceneIndex.exact("Asuma morre", "Dark"))
        assertNull(SceneIndex.exact("Wandinha dança na temporada 2"))
        assertNull(SceneIndex.exact("Cobra Kai"))
        assertNull(SceneIndex.exact("o episódio em que o Asuma não morre"))
        assertNull(SceneIndex.exact("o episódio depois de o Asuma morrer"))
        assertNull(SceneIndex.exact("a morte do Asuma","Série desconhecida"))
    }

    @Test fun partialEvidenceIsOnlyASuggestion() {
        val matches = SceneIndex.search("Hopper investiga as abóboras", "Stranger Things", 2)
        assertTrue(matches.size in 1..2)
        assertTrue(matches.all { it.first.series == "Stranger Things" })
        assertEquals("Stranger Things T2E1", matches.first().first.key)
        assertNull(SceneIndex.exact("Hopper investiga as abóboras","Stranger Things"))
        assertTrue(SceneIndex.search("o episódio em que").isEmpty())
        assertTrue(SceneIndex.search("Asuma", limit = 0).isEmpty())
        assertTrue(SceneIndex.search("Asuma", "Desconhecido").isEmpty())
    }

    @Test fun eventsAndTermsMatchThePackagedCatalogue() {
        val videos = Catalogue.episodes.map { it.videoId }
        val terms = requireNotNull(javaClass.getResourceAsStream("/aitv-episode-terms.tsv"))
            .bufferedReader().useLines { rows -> rows.map { it.substringBefore('\t') }.toList() }
        assertEquals(videos.size, terms.size)
        assertEquals(videos.toSet(), terms.toSet())
        val anchors = requireNotNull(javaClass.getResourceAsStream("/aitv-scenes.tsv"))
            .bufferedReader().useLines { rows -> rows.map { it.split('\t') }.toList() }
        val shows = mutableSetOf<String>()
        anchors.forEach { (id, _, expressions) ->
            val ep = Catalogue.episodes.single { it.videoId == id }
            shows += ep.series
            for (expression in expressions.split('|')) {
                assertEquals(expression, ep, SceneIndex.exact(expression, ep.series))
            }
        }
        assertEquals(Catalogue.shows.keys, shows)
    }
}
