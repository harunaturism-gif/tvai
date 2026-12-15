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
@Config(sdk=[34],qualifiers="w390dp-h844dp-port-xhdpi")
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
    @Test fun catalogFlow() {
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

    @Test fun tabs() {
        ui.onNodeWithText("O que vamos ver?").assertIsDisplayed()
        capture("chat")
        ui.onNodeWithText("Abre a Netflix").performClick()
        ui.onNodeWithContentDescription("Enviar").assertIsDisplayed()
        ui.onNodeWithText("Comando").performClick()
        ui.onNodeWithText("OK").assertIsDisplayed()
        capture("remote")
        ui.onNodeWithText("Temporizador").performClick()
        ui.onNodeWithText("30 min").assertIsDisplayed()
        capture("timer")
        ui.onNodeWithContentDescription("Definições").performClick()
        ui.onNodeWithText("OpenAI").assertExists()
        capture("settings")
        ui.onNodeWithText("Televisões e Bluetooth").performClick()
        ui.onNodeWithText("Emparelhar por IP").assertIsDisplayed()
        capture("devices")
    }
    @Test @Config(qualifiers="w320dp-h568dp-port-mdpi") fun compact() {
        ui.onNodeWithContentDescription("Ditar comando").assertIsDisplayed()
        capture("compact")
    }
    @Test @Config(qualifiers="w740dp-h360dp-land-mdpi") fun landscape() {
        ui.onNodeWithContentDescription("Ditar comando").assertIsDisplayed()
        capture("landscape")
    }
}
