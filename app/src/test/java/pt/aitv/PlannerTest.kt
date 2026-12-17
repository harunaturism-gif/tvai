package pt.aitv

import org.junit.Assert.*
import org.junit.Test

class PlannerTest {
    init { JvmStrings.load() }
    @Test fun casualTitle() = assertEquals(listOf(Action("open_content","trailer park boys")),Planner.plan("fixe, agora abre trailer park boys pra mim",Streaming.NETFLIX))
    @Test fun currentEpisode() = assertEquals(listOf(Action("play")),Planner.plan("da play no episódio pra mim",Streaming.NETFLIX))
    @Test fun combinedPlay() = assertEquals(listOf(Action("launch_app","Netflix"),Action("open_content","trailer park boys")),Planner.plan("abre Netflix e da play em trailer park boys"))
    private val netflix = Action("launch_app","Netflix")
    private val boys = Action("open_content","Trailer Park Boys")
    @Test fun netflix() = assertEquals(listOf(netflix),Planner.plan("Abre a Netflix."))
    @Test fun title() = assertEquals(listOf(boys),Planner.plan("Coloca Trailer Park Boys a dar.",Streaming.NETFLIX))
    @Test fun absolute() = assertEquals(listOf(Action("set_volume",20)),Planner.plan("Mete o volume a 20."))
    @Test fun relative() = assertEquals(listOf(Action("adjust_volume",-2)),Planner.plan("Baixa um pouco o volume."))
    @Test fun pause() = assertEquals(listOf(Action("pause")),Planner.plan("Pausa."))
    @Test fun timer() = assertEquals(listOf(Action("schedule_shutdown",30)),Planner.plan("Desliga daqui a 30 minutos."))
    @Test fun cancel() = assertEquals(listOf(Action("cancel_shutdown")),Planner.plan("Cancela o temporizador."))
    @Test fun search() = assertEquals(listOf(Action("launch_app","YouTube"),Action("search_content","jiu-jitsu")),
        Planner.plan("Abre o YouTube e procura vídeos de jiu-jitsu."))
    @Test fun back() = assertEquals(listOf(Action("navigate","BACK")),Planner.plan("Volta para onde estava."))
    @Test fun multi() = assertEquals(listOf(netflix,boys,Action("adjust_volume",-2),Action("schedule_shutdown",60)),
        Planner.plan("Abre a Netflix, coloca Trailer Park Boys, baixa o volume e desliga daqui a uma hora."))
    @Test fun request() = assertEquals(listOf(netflix,boys,Action("set_volume",15),Action("schedule_shutdown",45)),
        Planner.plan("Abre a Netflix, coloca Trailer Park Boys a dar, baixa o volume para 15 e desliga a televisão daqui a 45 minutos."))
    @Test fun natural() = assertEquals(listOf(netflix,boys,Action("set_volume",15),Action("schedule_shutdown",60)),
        Planner.plan("Quero ver Trailer Park Boys na Netflix com o volume baixo e desliga daqui a uma hora."))
    @Test fun english() = assertEquals(listOf(netflix,boys,Action("set_volume",18),Action("schedule_shutdown",60)),
        Planner.plan("Open Netflix and play Trailer Park Boys, set the volume to 18 and turn off the TV in an hour."))
    @Test fun brasil() = assertEquals(listOf(Action("launch_app","Disney+"),Action("pause")),
        Planner.plan("Abra o Disney+ e pause."))
    @Test fun noNegation() = assertTrue(Planner.plan("Não desligues a TV").isEmpty())
    @Test fun shortSearch() = assertEquals(listOf(Action("launch_app","YouTube"),Action("search_content","jazz")),Planner.plan("Procura jazz no YouTube"))
    @Test fun noPurchase() = assertTrue(Planner.plan("Compra o filme e instala").isEmpty())
    @Test fun unsafeTime() = assertTrue(Planner.plan("Desliga daqui a 9999 minutos").isEmpty())
    @Test fun publicIp() = assertTrue(runCatching { privateAddress("8.8.8.8") }.isFailure)
}
