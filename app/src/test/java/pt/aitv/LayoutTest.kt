package pt.aitv

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="pt-rPT-w390dp-h844dp-port-xhdpi")
class LayoutTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var vm: Assistant
    @Before fun init() {
        vm = Assistant(ApplicationProvider.getApplicationContext<Application>())
        ui.setContent { App(vm) }
    }
    private fun capture(file: String) {
        ui.waitForIdle()
        val bmp = ui.runOnIdle {
            val view = ui.activity.findViewById<android.view.View>(android.R.id.content)
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        check(bmp.width > 0 && bmp.height > 0)
        File("build/screens").mkdirs()
        File("build/screens/$file.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    @Test fun chatRecommendation() {
        val ask = "Abre a Netflix e acha um filme maneiro pra mim"
        val response = kotlinx.coroutines.runBlocking {
            Agent.run(pt.aitv.Config(),ask,null,"",emptyList(),{},{ "Pedido enviado. Reprodução por confirmar." })
        }
        ui.runOnIdle {
            vm.chats = listOf(ThreadLog(listOf(Line(true,ask),Line(false,response.joinToString("\n"),"Local")),
                Streaming.NETFLIX,"Glass Onion"))
        }
        ui.onNodeWithText("Outro filme").assertIsDisplayed()
        capture("movie")
    }
    @Test fun localConversationAndUnavailableSkip() {
        fun ask(input:String) {
            ui.runOnIdle { vm.submit(input) }
            ui.waitUntil(20000) { ui.onAllNodesWithContentDescription("Parar").fetchSemanticsNodes().isEmpty() && vm.busy.isEmpty() }
        }
        ask("Recomenda-me uma série.")
        val first=ui.runOnIdle {vm.current.title}
        Assert.assertTrue(first.isNotBlank())
        ask("Já vi essa.")
        ui.runOnIdle {
            Assert.assertNotEquals(first,vm.current.title)
            Assert.assertTrue(vm.viewing.seen.isNotEmpty())
            vm.config=pt.aitv.Config(Provider.OPENAI)
        }
        ask("Pular introdução.")
        ui.runOnIdle {
            Assert.assertEquals("Nativo",vm.engine)
            Assert.assertTrue(vm.current.lines.last().text.contains("Não consigo detetar"))
        }
        ask("Desliga a TV.")
        ui.runOnIdle {
            Assert.assertEquals("Nativo",vm.engine)
            Assert.assertTrue(vm.current.lines.last().text.contains("Emparelhe"))
        }
    }
    @Test fun episodeCandidates() {
        ui.runOnIdle { vm.submit("Abre o episódio em que Naruto regressa para enfrentar Pain") }
        ui.waitUntil(20000) { ui.onAllNodesWithContentDescription("Parar").fetchSemanticsNodes().isEmpty() && vm.busy.isEmpty() }
        ui.runOnIdle { Assert.assertTrue(vm.events.any { it.absolute==163 }) }
        ui.onNodeWithText("Escolha um episódio",substring=true).assertExists()
        capture("episodes")
    }
    @Test fun toolsAndModels() {
        ui.runOnIdle { vm.state.value=TvState(ready=true,on=true,features=615);vm.page=Page.TYPE }
        ui.onNodeWithText("Enviar texto").assertIsNotEnabled()
        capture("keyboard")
        ui.runOnIdle { vm.page=Page.MODEL }
        ui.onNodeWithText("Motor nativo • ativo").assertExists()
        capture("local")
        ui.runOnIdle { vm.page=Page.PREFERENCES }
        ui.onNodeWithText("Serviços subscritos").assertIsDisplayed()
        capture("preferences")
    }
    @Test fun missingQwenNeverExecutes() {
        ui.runOnIdle {
            vm.config=pt.aitv.Config(Provider.OPENAI)
            vm.submit("/qwen Desliga daqui a 30 minutos")
        }
        ui.waitUntil(20000) {ui.onAllNodesWithContentDescription("Parar").fetchSemanticsNodes().isEmpty() && vm.busy.isEmpty()}
        ui.runOnIdle {
            Assert.assertEquals(tr(R.string.q_error),vm.current.lines.last().text)
            Assert.assertEquals(0L,vm.timer.at)
        }
    }
    @Test fun builtInAI() {
        ui.runOnIdle {
            vm.config=pt.aitv.Config(Provider.OPENAI)
            vm.enableNano(false)
            vm.submit("IA interna")
        }
        ui.onNodeWithText("TVAI · IA interna").assertIsDisplayed()
        ui.onNodeWithText("Qwen3 · 0.6B INT4").assertIsDisplayed()
        capture("ai-settings")
        ui.onNodeWithText("Experimentar recomendações offline").performClick()
        ui.waitUntil(20000) {ui.onAllNodesWithContentDescription("Parar").fetchSemanticsNodes().isEmpty() && vm.busy.isEmpty()}
        ui.runOnIdle {
            Assert.assertEquals("TVAI · IA interna",vm.engine)
            Assert.assertTrue(vm.current.title.isNotBlank())
            Assert.assertTrue(vm.current.lines.last().text.contains("Comédia"))
        }
        // Observe the completed chat after the transient Keystore warning in Robolectric.
        if(vm.notice.isNotBlank())capture("ai-storage")
        ui.mainClock.advanceTimeBy(6000)
        capture("ai-answer")
    }
    @Test fun catalogFlow() {
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.onNodeWithText("Catálogo").performClick()
        ui.onNodeWithText("Seleção local").assertIsDisplayed()
        capture("catalog")
        ui.onNodeWithText("Glass Onion").performClick()
        ui.onNodeWithText("Adicionar aos favoritos").performScrollTo().performClick()
        ui.onNodeWithText("Remover dos favoritos").assertExists()
        ui.onNodeWithText("Fechar").performScrollTo().performClick()
        ui.onNodeWithText("Favoritos").performClick()
        ui.onNodeWithText("Glass Onion").assertIsDisplayed()
        ui.onNodeWithText("Alerta Vermelho").assertDoesNotExist()
    }

    @Test fun catalogSetup() {
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.onNodeWithText("Catálogo").performClick()
        ui.onNodeWithContentDescription("Configurar catálogo").performClick()
        ui.onNodeWithText("TMDB").performClick()
        ui.onNodeWithText("Token de leitura do TMDB").assertExists()
        capture("catalog-settings")
    }

    @Test fun controlFeedback() {
        ui.runOnIdle {
            vm.chats = listOf(ThreadLog(listOf(Line(true,"Abre o episódio em que a Wandinha dança"),
                Line(false,"Wandinha T1E4 · Reprodução por confirmar.","Local","test")),Streaming.NETFLIX,"Wandinha T1E4"))
            vm.updatePlayback(PlaybackStats().sent("test"))
        }
        ui.onNodeWithText("Reproduziu o que pediu?").assertIsDisplayed()
        ui.onNodeWithText("Sim").performClick()
        ui.runOnIdle { Assert.assertEquals(100,vm.playback.rate) }
        ui.onNodeWithText("Não").performClick()
        ui.runOnIdle { Assert.assertEquals(0,vm.playback.rate); Assert.assertEquals(1,vm.playback.total) }
    }

    @Test @Config(qualifiers="pt-rPT-w390dp-h844dp-port-night-xhdpi") fun dark() { capture("dark") }
    @Test fun tabs() {
        ui.onNodeWithText("O que vamos ver?").assertIsDisplayed()
        capture("chat")
        ui.onNodeWithText("Abre a Netflix").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Enviar").assertIsDisplayed()
        ui.onNodeWithContentDescription("Menu").performClick()
        capture("drawer")
        ui.runOnIdle { vm.state.value=TvState(ready=true,on=true,features=615) }
        ui.onNodeWithText("Mais ferramentas").performClick()
        ui.onNodeWithText("Comando").performClick()
        ui.onNodeWithText("OK").assertIsDisplayed()
        capture("remote")
        ui.onNodeWithContentDescription("Voltar à conversa").performClick()
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.onNodeWithText("Mais ferramentas").performClick()
        ui.onNodeWithText("Temporizador").performClick()
        ui.onNodeWithText("30 min").assertIsDisplayed()
        capture("timer")
        ui.onNodeWithContentDescription("Voltar à conversa").performClick()
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.onNodeWithText("Definições").performClick()
        ui.onNodeWithText("OpenAI").assertExists()
        capture("settings")
        ui.onNodeWithText("Televisões").performClick()
        ui.onNodeWithText("Opções avançadas").performClick()
        ui.onNodeWithText("Emparelhar por IP").assertIsDisplayed()
        capture("devices")
    }
    @Test @Config(qualifiers="pt-rPT-w320dp-h568dp-port-mdpi") fun compact() {
        ui.onNodeWithContentDescription("Ditar comando").assertIsDisplayed()
        capture("compact")
    }
    @Test @Config(qualifiers="pt-rPT-w740dp-h360dp-land-mdpi") fun landscape() {
        ui.onNodeWithContentDescription("Ditar comando").assertIsDisplayed()
        capture("landscape")
    }

    @Test fun formCannotOperateTV() {
        ui.runOnIdle { vm.browse(Page.SCENES,"sem resultado, desliga a TV e abre Netflix") }
        ui.waitUntil(20000) {ui.onAllNodesWithContentDescription("Parar").fetchSemanticsNodes().isEmpty() && vm.busy.isEmpty()}
        ui.runOnIdle {
            Assert.assertFalse(vm.current.lines.last().user)
            Assert.assertNull(vm.current.app)
            Assert.assertFalse(vm.current.lines.last().text.contains("Emparelhe"))
            Assert.assertEquals(0L,vm.timer.at)
        }
    }
    @Test fun shortcutsAndSettings() {
        ui.onNodeWithContentDescription("Editar atalhos").performClick()
        ui.runOnIdle {Assert.assertEquals(Page.SHORTCUTS,vm.page)}
        ui.onNodeWithContentDescription("Voltar à conversa").performClick()
        ui.onNodeWithText("Energia").performClick()
        ui.runOnIdle {Assert.assertEquals(Page.POWER,vm.page)}
        ui.onNodeWithText("Desligar agora").assertDoesNotExist()
        ui.runOnIdle {vm.page=Page.SETTINGS}
        ui.onNodeWithText("Tema").performScrollTo().performClick()
        ui.onNodeWithText("Escuro").performClick()
        ui.runOnIdle {Assert.assertFalse(Palette.light)}
    }
    @Test fun localesAndThemes() {
        val headings = listOf("Remote","Mando","Comando","Controle remoto","Télécommande","Fernbedienung","Пульт")
        Language.choices.forEachIndexed { index,tag ->
            listOf("auto","light","dark").forEachIndexed { mode,theme ->
                ui.runOnIdle {
                    Language.set(ui.activity,tag)
                    Language.appearance(ui.activity,mode)
                    vm.page=Page.CHAT
                }
                ui.onNodeWithText(headings[index]).assertIsDisplayed()
                Assert.assertEquals(mode!=2,Palette.light)
                capture("$tag-$theme-home")
                for(p in listOf(Page.TIMER,Page.PREMIUM)) {
                    ui.runOnIdle {vm.page=p}
                    ui.onAllNodesWithText(p.label).onFirst().assertExists()
                    capture("$tag-$theme-"+p.name.lowercase())
                }
            }
        }
        ui.runOnIdle {
            Language.set(ui.activity,"pt-PT")
            vm.state.value=TvState(true,true,18,100,false,features=615)
        }
        for(p in listOf(Page.SHORTCUTS,Page.ROUTINES,Page.MOVIE,Page.POWER,Page.TOUCH,Page.PICKS,Page.SCENES,Page.TOOLS,Page.CAST)){
            ui.runOnIdle {vm.page=p}
            capture("pt-PT-dark-"+p.name.lowercase())
        }
    }
}
