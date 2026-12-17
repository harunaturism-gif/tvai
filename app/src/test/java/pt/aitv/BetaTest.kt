package pt.aitv

import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking

class BetaTest {
    init { JvmStrings.load() }
    @Test fun regressions() {
        val commands = mapOf(
            "Desliga a TV." to "power_off", "Desliga daqui a um minuto." to "schedule_shutdown",
            "Cancela o temporizador." to "cancel_shutdown", "Pular introdução." to "skip_intro",
            "Pula o resumo" to "skip_recap", "Skip intro" to "skip_intro", "Avança 30 segundos" to "seek",
            "Próximo episódio" to "next_episode", "Abre a Netflx." to "launch_app", "Abre a Netflix." to "launch_app",
            "Escolhe um filme maneiro pra mim." to "recommend_movie", "Mostra esta fotografia na televisão." to "cast_photo",
            "Reproduz este vídeo." to "cast_video", "Quero escrever na TV." to "type_on_tv",
            "da play no episódio pra mim" to "play","Escreve João" to "input_text",
            "Abre o episódio em que o Asuma morre." to "open_episode")
        for((input,op) in commands) assertEquals(input,op,Planner.plan(input).singleOrNull()?.op)
        assertEquals(listOf(Action("recommend_movie"),Action("adjust_volume","-2"),Action("schedule_shutdown","60")),
            Planner.plan("Abre a Netflix, escolhe uma série, baixa o volume e desliga daqui a uma hora."))
        assertEquals("recommend_movie",Planner.plan("Não gostei, escolhe outro.",null,"Bird Box").single().op)
        assertEquals(Action("open_content","Bird Box"),Planner.plan("Mete a dar.",null,"Bird Box").single())
        assertEquals(Action("input_text","desliga a TV"),Planner.plan("escreve desliga a TV").single())
        assertTrue(Planner.plan("Não desliga a TV").isEmpty())
    }

    @Test fun metadataRetrieval() {
        val samples=listOf(
            "Abre o episódio em que Naruto enfrenta Pain." to 164,
            "Naruto regressa para defender a vila contra Pain" to 163,
            "Quero ver a luta do Rock Lee contra Gaara." to 48,
            "Abre o episódio em que o Walter White diz I am the one who knocks." to 39,
            "Coloca o episódio em que o Asuma morre" to 80,
            "Leonard buys a time machine from a movie" to 14,
            "Penny tries online gaming" to 20,
            "Sheldon refuses to drive intervention" to 22,
            "Physics bowl Sheldon" to 13,
            "Koothrappali blind date" to 8,
            "Sheldon gets sick and Leonard avoids him" to 11,
            "The Mandalorian helps a rookie bounty hunter" to 5,
            "Grogu explores a ruined planet" to 18,
            "Ahsoka Tano on Corvus" to 13,
            "Former imperials get amnesty" to 19,
            "Mandalorian child travels to ancient site" to 14,
            "Mandalorian hidden covert" to 20,
            "The Boys starlight visits Sage Grove" to 14,
            "Hughie and Annie argument Frenchie captured" to 8,
            "Homelander Believe Expo speech" to 5,
            "The Boys invitation to herogasm" to 22,
            "Westworld maeve finds felix and sylvester" to 13,
            "Westworld rescue team finds Bernard" to 11,
            "Akecheta finds the door" to 20,
            "Westworld william visits father in law" to 14,
            "King Robert summons Eddard Stark" to 1,
            "Catelyn tries to broker peace with Stannis and Renly" to 14,
            "Theon holds fort Arya debt with Jaqen" to 18,
            "Tyrion joins his father army" to 8,
            "Sansa says too much and Shae asks Tyrion for a favor" to 22)
        val shows=listOf("Naruto Shippuden","Naruto Shippuden","Naruto","Breaking Bad","Naruto Shippuden")+
            List(6){"The Big Bang Theory"}+List(6){"The Mandalorian"}+List(4){"The Boys"}+List(4){"Westworld"}+List(5){"Game of Thrones"}
        val results=samples.mapIndexed { i,(q,no) ->
            val rows=Events.rank(q)
            val index=rows.indexOfFirst { it.absolute==no && it.show==shows[i] }
            println("$q → "+rows.firstOrNull()?.label+" | posição "+(index+1))
            index
        }
        println("Top1="+results.count {it==0}+" Top5="+results.count {it>=0}+" n="+results.size)
        assertEquals("Breaking Bad T4E6",Events.quoted(samples[3].first)?.verified()?.key)
        assertEquals(listOf(0,0,0,0,0),results.take(5))
        assertTrue(results.count { it>=0 }>=26)
    }
    @Test fun plannerTiming() {
        val commands=listOf("Abre a Netflix","Mete o volume a 20","Pausa","Desliga a TV","Desliga daqui a uma hora")
        repeat(30){Planner.plan(commands[it%5])}
        val ms=List(250){ val t=System.nanoTime();Planner.plan(commands[it%5]);(System.nanoTime()-t)/1000 }.sorted()
        println("Planner JVM n=250 p50="+ms[124]+" us p95="+ms[237]+" us")
    }
    @Test fun dedupAndCastRanges() {
        val a=Tv("Sala","192.168.1.12","A")
        val b=Tv("Sala","192.168.1.13","B")
        assertEquals(listOf(b),availableTvs(listOf(a),listOf(a,a,b,b)))
        assertEquals(2L..6L,byteRange("bytes=2-6",10))
        assertEquals(8L..9L,byteRange("bytes=-2",10))
        assertNull(byteRange("bytes=50-",10))
    }
    @Test fun powerKeyGuard() = runBlocking {
        val keys=mutableListOf<Int>()
        lateinit var wire:RemoteV2
        wire=RemoteV2 { packet -> Packet(packet).sub(10)?.let {
            keys+=it.int(1)
            assertEquals(3,it.int(2))
            wire.receive(Packet(proto(40 to proto(1 to 0))))
        } }
        val s=object: ActiveTv {
            override val tv=Tv("Test","192.168.0.2","power")
            override val state get()=wire.state
            override val remote get()=wire
        }
        assertTrue(Power.off(s).contains("desconhecido"))
        wire.receive(Packet(proto(1 to proto(1 to 615))))
        wire.receive(Packet(proto(40 to proto(1 to 1))))
        assertTrue(Power.off(s).contains("confirmou"))
        Power.off(s)
        assertEquals(listOf(26),keys)
    }
}
