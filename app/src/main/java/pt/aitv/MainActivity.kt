package pt.aitv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.*
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: Assistant by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent { App(vm) }
    }
    override fun onStart() { super.onStart(); vm.foreground(true) }
    override fun onStop() { vm.foreground(false); super.onStop() }
}

@Composable fun App(vm: Assistant) {
    val page = vm.page
    val live by vm.state.collectAsState()
    val main = page.ordinal <= 3
    fun back() { vm.page = if (page == Page.SETUP) Page.LIBRARY else Page.CHAT }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focus = LocalFocusManager.current
    val snack = remember { SnackbarHostState() }
    val notice = vm.notice
    LaunchedEffect(notice) {
        if (notice.isNotEmpty()) {
            snack.currentSnackbarData?.dismiss()
            snack.showSnackbar(notice,duration=SnackbarDuration.Short)
            vm.notice = ""
        }
    }
    BackHandler(page != Page.CHAT) { back() }
    MaterialTheme(colorScheme=scheme) {
        Surface(color=night,contentColor=ink,modifier=Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
                Column(Modifier.widthIn(max=640.dp).fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                        if (page == Page.CHAT) CircleKey("history","Histórico") { vm.page=Page.HISTORY }
                        else CircleKey("back","Voltar") { back() }
                        Text(if (page == Page.CHAT) "AI TV Assistant" else page.label,Modifier.weight(1f),
                            fontSize=19.sp,letterSpacing=(-0.4).sp,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)
                        if (page == Page.LIBRARY) CircleKey("gear","Configurar catálogo") { vm.page=Page.SETUP }
                        else if (main) CircleKey("gear","Definições") { vm.page=Page.SETTINGS }
                        else Spacer(Modifier.size(48.dp))
                    }
                    if (main && !keyboard && page != Page.LIBRARY) {
                        Row(Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).background(panel)
                            .border(1.dp,edge,CircleShape).clickable { vm.page = Page.DEVICES }
                            .padding(horizontal=14.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Glyph("tv",if (live.ready) mint else lilac,17)
                            val text = vm.tv?.let { it.name.take(28) + if (live.ready) " · Conectada" else " · Sem ligação" } ?: "Ligar televisão"
                            Text(text,color=if (live.ready) mint else ink,fontSize=13.sp,fontWeight=FontWeight.Medium,
                                maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,fill=false))
                            Glyph("chevron",soft,15)
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        when(page) {
                            Page.CHAT -> Chat(vm,keyboard)
                            Page.LIBRARY -> Browse(vm)
                            Page.SETUP -> CatalogSettings(vm)
                            Page.DEVICES -> Devices(vm)
                            Page.SETTINGS -> SettingsScreen(vm)
                            Page.HISTORY -> History(vm)
                            Page.REMOTE -> Remote(vm,live)
                            Page.TIMER -> Timers(vm)
                        }
                    }
                    if (vm.busy.isNotEmpty() && page != Page.CHAT) Progress(vm)
                    if (main && !keyboard) {
                        HorizontalDivider(color=Color(0xFF252530))
                        Row(Modifier.fillMaxWidth().heightIn(min=74.dp),verticalAlignment=Alignment.CenterVertically) {
                            listOf(Page.CHAT,Page.LIBRARY,Page.REMOTE,Page.TIMER).forEach {
                                val active = it == page
                                val color = if (active) lilac else soft
                                Column(Modifier.weight(1f).clickable { focus.clearFocus(); vm.page = it }.padding(vertical=9.dp),
                                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(60.dp,32.dp).clip(CircleShape)
                                        .background(if (active) Color(0xFF302844) else Color.Transparent),contentAlignment=Alignment.Center) {
                                        Glyph(it.icon,color,22)
                                        if (it == Page.TIMER && vm.timer.at > 0) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(6.dp).background(mint,CircleShape))
                                    }
                                    Text(if (it == Page.TIMER && LocalConfiguration.current.screenWidthDp < 370) "Timer" else it.label,
                                        color=color,fontSize=12.sp,lineHeight=16.sp,fontWeight=if (active) FontWeight.SemiBold else FontWeight.Normal)
                                }
                            }
                        }
                    }
                }
                SnackbarHost(snack,Modifier.align(Alignment.BottomCenter).padding(bottom=if (main && !keyboard) 80.dp else 8.dp))
            }
        }
        if (vm.asking) Confirm("Enviar OK à televisão?","Verifique a seleção na TV. OK pode confirmar uma compra, instalação ou alteração.",{ vm.answer(false) }) { vm.answer(true) }
        if (vm.pairing != null) PinDialog(vm)
    }
}

@Composable fun Progress(vm: Assistant) {
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(17.dp),strokeWidth=2.dp)
        Text(vm.busy,Modifier.padding(start=12.dp).weight(1f),fontSize=14.sp,color=lilac)
        TextButton(onClick=vm::cancel) { Text("Cancelar") }
    }
}

@Composable private fun Chat(vm: Assistant, keyboard: Boolean) {
    val lines = vm.current.lines
    val focus = LocalFocusManager.current
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val text = it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) vm.draft = text
    }
    fun speak() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT,"Diga um comando para a TV")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
        runCatching { voice.launch(intent) }.onFailure { vm.notice = "Reconhecimento de voz indisponível neste dispositivo." }
    }
    fun send() {
        if (vm.draft.isBlank() || vm.busy.isNotEmpty()) return
        focus.clearFocus()
        vm.submit()
    }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (lines.isEmpty()) {
                val compact = maxHeight < 485.dp
                val narrow = maxWidth < 365.dp
                val height = maxHeight
                val short = height < 350.dp
                val landscape = height < 238.dp
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min=height)
                    .padding(horizontal=if (narrow) 16.dp else 23.dp,vertical=if (short) 4.dp else 10.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    if (landscape) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            if (!narrow && height >= 84.dp) Hero(true)
                            Column {
                                Text("O que vamos ver?",style=heroFont,fontSize=22.sp,lineHeight=27.sp)
                                if (height >= 64.dp) Text("Escreva ou diga um comando.",fontSize=14.sp,color=soft)
                            }
                        }
                    } else {
                        if (!short && !keyboard) {
                            Hero(compact)
                            Spacer(Modifier.height(if (compact) 5.dp else 14.dp))
                        }
                        Text("O que vamos ver?",style=heroFont,fontSize=if (compact) 25.sp else 30.sp,
                            lineHeight=if (compact) 31.sp else 36.sp,textAlign=TextAlign.Center)
                        if (height > 275.dp) {
                            Spacer(Modifier.height(6.dp))
                            Text(if (narrow) "Escreva ou diga um comando." else "Escreva ou diga um comando para a TV.",
                                color=soft,fontSize=if (compact) 14.sp else 15.sp,lineHeight=20.sp,textAlign=TextAlign.Center)
                        }
                        if (!keyboard) {
                            Spacer(Modifier.height(if (short) 10.dp else if (compact) 19.dp else 34.dp))
                            Suggest("netflix","Abre a Netflix",compact) { vm.draft = it }
                            Suggest("movie",if (narrow) "Escolhe um filme" else "Escolhe um filme para mim",compact) { vm.draft = "Abre a Netflix e escolhe um filme pra mim" }
                            Suggest("moon",if (narrow) "Desliga em 30 minutos" else "Desliga daqui a 30 minutos",compact) { vm.draft = it }
                        }
                    }
                }
            } else {
                val list = rememberLazyListState()
                LaunchedEffect(lines.lastOrNull(),keyboard) { list.scrollToItem(lines.lastIndex) }
                LazyColumn(Modifier.fillMaxSize(),list,contentPadding=PaddingValues(19.dp,22.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
                    items(lines) { line ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=if (line.user) Arrangement.End else Arrangement.Start) {
                            if (!line.user) Box(Modifier.size(32.dp).background(Color(0xFF312849),CircleShape),contentAlignment=Alignment.Center) {
                                Glyph("tv",lilac,18)
                            }
                            if (line.user) {
                                Text(line.text,color=ink,fontSize=16.sp,lineHeight=23.sp,
                                    modifier=Modifier.fillMaxWidth(.88f).wrapContentWidth(Alignment.End)
                                        .background(Color(0xFF393054),RoundedCornerShape(20.dp,20.dp,5.dp,20.dp)).padding(16.dp,12.dp))
                            } else Column(Modifier.weight(1f).padding(start=12.dp,top=3.dp)) {
                                if (line.source.isNotBlank()) Text(line.source,color=lilac,fontSize=13.sp,
                                    fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=5.dp))
                                SelectionContainer { Text(line.text,color=ink,fontSize=16.sp,lineHeight=23.sp) }
                                Feedback(vm,line.attempt)
                                if (line === lines.last() && vm.busy.isEmpty() && !keyboard) {
                                    val title = vm.current.title
                                    val movie = remember(title,vm.snapshot) { if (title.isBlank()) null else Picks(vm.snapshot).find(title) }
                                    val episode = if (title.isNotEmpty()) Catalogue.episode(title) else null
                                    val ask = line.text.contains("Diga «abre esse»") || line.text.contains("Pode dizer «abre esse»")
                                    if (movie != null || episode != null) {
                                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=6.dp),
                                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                            if (ask) AssistChip(onClick={ vm.submit("Abre esse") },label={ Text("Abrir na TV") })
                                            if (movie != null) {
                                                val series = movie.kind == "tv"
                                                AssistChip(onClick={ vm.submit(if (series) "Sugere outra série" else "Sugere outro filme") },
                                                    label={ Text(if (series) "Outra série" else "Outro filme") })
                                                AssistChip(onClick={ vm.updateTaste(vm.taste.like(movie)) },
                                                    label={ Text(if (movie.preferenceId in vm.taste.likes) "Favorito ✓" else "Favoritar") })
                                            }
                                            if (episode != null && !ask) {
                                                AssistChip(onClick={ vm.submit("Tenta de novo") },label={ Text("Tentar outra ligação") })
                                                AssistChip(onClick={ vm.submit("Próximo episódio") },label={ Text("Próximo") })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (vm.tv == null) item { OutlinedButton(onClick={ vm.page = Page.DEVICES }) { Text("Ligar televisão") } }
                }
            }
        }
        if (vm.busy.isNotEmpty()) Progress(vm)
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=14.dp).clip(RoundedCornerShape(31.dp))
            .background(panel).border(1.dp,Color(0xFF383744),RoundedCornerShape(31.dp)).padding(8.dp),
            verticalAlignment=Alignment.CenterVertically) {
            BasicTextField(vm.draft,{ vm.draft = it.take(1000) },Modifier.weight(1f).padding(start=12.dp,end=8.dp),
                textStyle=TextStyle(color=ink,fontSize=16.sp,lineHeight=22.sp),cursorBrush=SolidColor(lilac),
                maxLines=4,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
                keyboardActions=KeyboardActions(onSend={ send() }),
                decorationBox={ inner ->
                    Box { if (vm.draft.isEmpty()) Text("Mensagem para a TV",fontSize=16.sp,color=soft); inner() }
                })
            when {
                vm.busy.isNotBlank() -> CircleKey("stop","Parar",lilac,night,46) { vm.cancel() }
                vm.draft.isNotBlank() -> CircleKey("send","Enviar",lilac,night,46) { send() }
                else -> CircleKey("mic","Ditar comando",lilac,night,46) { speak() }
            }
        }
    }
}
@Composable private fun Suggest(id: String, text: String, compact: Boolean, click: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp).clip(cardShape).background(Color(0xFF1A1A23))
        .border(1.dp,Color(0xFF2D2D39),cardShape).clickable { click(text) }
        .padding(horizontal=14.dp,vertical=if (compact) 9.dp else 13.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(when (id) { "movie" -> Color(0xFF1E3938); "moon" -> Color(0xFF302847); "netflix" -> Color(0xFF0B0B11); else -> Color(0xFF302026) },RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center) {
            when(id) {
                "movie" -> Glyph("play",mint,19)
                "netflix" -> Text("N",fontSize=22.sp,fontWeight=FontWeight.Black,color=Color(0xFFFF2334),letterSpacing=(-1).sp)
                "youtube" -> Canvas(Modifier.size(22.dp,16.dp)) {
                    drawRoundRect(Color(0xFFFF2237),cornerRadius=CornerRadius(size.height*.29f))
                    drawPath(Path().apply { moveTo(size.width*.4f,size.height*.26f); lineTo(size.width*.71f,size.height*.5f); lineTo(size.width*.4f,size.height*.74f); close() },Color.White)
                }
                else -> Glyph(id,lilac,20)
            }
        }
        Text(text,Modifier.weight(1f).padding(horizontal=if (compact) 9.dp else 12.dp),fontSize=if (compact) 14.sp else 15.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium)
        Glyph("diagonal",soft,18)
    }
}
