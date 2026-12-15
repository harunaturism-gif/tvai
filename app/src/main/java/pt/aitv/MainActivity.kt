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
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.clearAndSetSemantics

class MainActivity : androidx.fragment.app.FragmentActivity() {
    private val vm: Assistant by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App(vm) }
    }
    override fun onStart() { super.onStart(); vm.foreground(true) }
    override fun onStop() { vm.foreground(false); super.onStop() }
}

@Composable fun App(vm: Assistant) {
    val page = vm.page
    val live by vm.state.collectAsState()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    Palette.light = isSystemInDarkTheme().not()
    fun closeDrawer() { scope.launch { drawer.close() } }
    BackHandler(drawer.isOpen) { closeDrawer() }
    fun back() { vm.page = if (page in listOf(Page.SETUP, Page.SEASON)) Page.LIBRARY else Page.CHAT }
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
        ModalNavigationDrawer(drawerState=drawer,gesturesEnabled=page==Page.CHAT, drawerContent={
            ModalDrawerSheet(modifier=if(drawer.isOpen) Modifier else Modifier.clearAndSetSemantics {},drawerContainerColor=night) {
                SideMenu(vm) { closeDrawer() }
            }
        }) {
        Surface(color=night,contentColor=ink,modifier=Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
                Column(Modifier.widthIn(max=640.dp).fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(page==Page.CHAT) {
                            CircleKey("menu","Menu") { focus.clearFocus();scope.launch { drawer.open() } }
                            Text("TVAI",fontWeight=FontWeight.Bold,fontSize=20.sp)
                            Row(Modifier.weight(1f).padding(horizontal=10.dp).heightIn(min=44.dp).clip(CircleShape)
                                .clickable { vm.page=Page.DEVICES },verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally)) {
                                Glyph("tv",if(live.ready) mint else soft,16)
                                Text(vm.tv?.name?:"Ligar televisão",Modifier.weight(1f,false),maxLines=1,overflow=TextOverflow.Ellipsis,
                                    fontSize=13.sp,color=if(live.ready) mint else soft)
                                Glyph("chevron",soft,14)
                            }
                            if(vm.timer.at>0) CircleKey("clock","Temporizador",tint=mint,diameter=40){vm.page=Page.TIMER}
                            CircleKey("edit","Nova conversa") { vm.openChat() }
                        } else {
                            CircleKey("back","Voltar à conversa") { back() }
                            Text(page.label,Modifier.weight(1f),fontSize=19.sp,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)
                            if (page == Page.LIBRARY) CircleKey("gear","Configurar catálogo") { vm.page=Page.SETUP }
                            else Spacer(Modifier.size(48.dp))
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
                            else -> ToolsPage(vm)
                        }
                    }
                    if (vm.busy.isNotEmpty() && page != Page.CHAT) Progress(vm)
                }
                SnackbarHost(snack,Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp))
            }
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
    var attachments by remember { mutableStateOf(false) }
    if(attachments) Attachments(vm) { attachments=false }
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
                LaunchedEffect(lines.lastOrNull(),keyboard,vm.partial) { list.scrollToItem(if(vm.partial.isEmpty()) lines.lastIndex else lines.size) }
                LazyColumn(Modifier.fillMaxSize(),list,contentPadding=PaddingValues(19.dp,22.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
                    items(lines) { line ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=if (line.user) Arrangement.End else Arrangement.Start) {
                            if (line.user) {
                                Text(line.text,color=ink,fontSize=16.sp,lineHeight=23.sp,
                                    modifier=Modifier.fillMaxWidth(.88f).wrapContentWidth(Alignment.End)
                                        .background(panel,RoundedCornerShape(22.dp)).padding(16.dp,12.dp))
                            } else Column(Modifier.weight(1f).padding(top=3.dp)) {
                                if (line.source.isNotBlank()) Text(line.source,color=lilac,fontSize=13.sp,
                                    fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=5.dp))
                                SelectionContainer { Text(markdown(line.text),color=ink,fontSize=16.sp,lineHeight=25.sp) }
                                Feedback(vm,line.attempt)
                                if (line === lines.last() && vm.busy.isEmpty() && !keyboard) {
                                    val title = vm.current.title
                                    val movie = remember(title,vm.snapshot,vm.results) { if (title.isBlank()) null else vm.picks.find(title) }
                                    val episode = if (title.isNotEmpty()) Catalogue.episode(title) else null
                                    val ask = line.text.contains("Diga «abre esse»") || line.text.contains("Pode dizer «abre esse»")
                                    if(vm.events.isNotEmpty()) vm.events.forEach { EventChoice(vm,it) }
                                    else if (movie != null || episode != null) {
                                        if(movie!=null) PickCard(vm,movie)
                                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=6.dp),
                                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                            if (ask && movie==null) AssistChip(onClick={ vm.submit("Abre esse") },label={ Text("Abrir na TV") })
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
                    if (vm.partial.isNotBlank()) item { Text(markdown(vm.partial),lineHeight=25.sp) }
                }
            }
        }
        if (vm.busy.isNotEmpty()) Progress(vm)
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=14.dp).clip(RoundedCornerShape(31.dp))
            .background(panel).border(1.dp,edge,RoundedCornerShape(31.dp)).padding(8.dp),
            verticalAlignment=Alignment.CenterVertically) {
            CircleKey("plus","Anexos",diameter=42) { focus.clearFocus();attachments=true }
            BasicTextField(vm.draft,{ vm.draft = it.take(1000) },Modifier.weight(1f).padding(start=12.dp,end=8.dp),
                textStyle=TextStyle(color=ink,fontSize=16.sp,lineHeight=22.sp),cursorBrush=SolidColor(lilac),
                maxLines=4,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
                keyboardActions=KeyboardActions(onSend={ send() }),
                decorationBox={ inner ->
                    Box { if (vm.draft.isEmpty()) Text("Pergunte ao TVAI",fontSize=16.sp,color=soft); inner() }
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
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp).clip(cardShape).background(night)
        .border(1.dp,edge,cardShape).clickable { click(text) }
        .padding(horizontal=14.dp,vertical=if (compact) 9.dp else 13.dp),verticalAlignment=Alignment.CenterVertically) {
        Glyph(when(id) { "movie" -> "play"; "netflix" -> "tv"; else -> id },lilac,20)
        Text(text,Modifier.weight(1f).padding(horizontal=if (compact) 9.dp else 12.dp),fontSize=if (compact) 14.sp else 15.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium)
        Glyph("diagonal",soft,18)
    }
}
