package pt.aitv

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as TestSdk
import org.robolectric.annotation.GraphicsMode

/** Start the manifest activity and send text through the real composer.
 * There is no paired television or configured API in this test. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@TestSdk(sdk=[34],qualifiers="w390dp-h844dp-port-xhdpi")
class LaunchTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun sendAndOpenSuggestion() {
        ui.onNodeWithText("O que vamos ver?").assertIsDisplayed()
        ui.onNode(hasSetTextAction()).performTextInput("me indica um filme de terror")
        ui.onNodeWithContentDescription("Enviar").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Abrir na TV").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Bird Box",substring=true).assertIsDisplayed()
        ui.onNodeWithText("Abrir na TV").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Emparelhe uma TV",substring=true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Emparelhe uma TV",substring=true).assertIsDisplayed()
    }

    @Test fun oldHistoryAndNewProviderLabel() {
        val history = ThreadLog.load("""[{"lines":[[true,"Abre a Netflix"],[false,"Enviado."]],"title":"Trailer Park Boys","app":"Netflix"}]""").first()
        Assert.assertEquals("",history.lines.last().source)
        Assert.assertEquals(Streaming.NETFLIX,history.app)
        Assert.assertEquals("Trailer Park Boys",history.title)
        val current = history.copy(lines=history.lines + Line(false,"Pausa","OpenAI"))
        Assert.assertEquals(current,ThreadLog.load("[" + current.json().toString() + "]").first())
    }
}
