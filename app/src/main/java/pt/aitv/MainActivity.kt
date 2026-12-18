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
    private lateinit var store:Commerce
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Language.refresh(this)
        if(savedInstanceState==null) navigate(intent)
        store=Commerce(this)
        setContent { App(vm,store) }
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        navigate(intent)
    }
    private fun navigate(intent:Intent) {
        QuickAccess.page(intent.action)?.let { vm.page=it }
    }
    override fun onStart() { super.onStart(); vm.foreground(true);store.refresh() }
    override fun onDestroy() {store.close();super.onDestroy()}
    override fun onStop() { vm.foreground(false); super.onStop() }
}

@Composable internal fun App(vm: Assistant,store:Commerce?=null) {
    key(Language.tag) { Shell(vm,store) }
}
@Composable private fun Shell(vm:Assistant,store:Commerce?) {
    val page = vm.page
    val live by vm.state.collectAsState()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    Palette.light = when(Language.theme){1->true;2->false;else->!isSystemInDarkTheme()}
    val window=(androidx.compose.ui.platform.LocalContext.current as? ComponentActivity)?.window
    if(window!=null) SideEffect {
        val bars=androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
        bars.isAppearanceLightStatusBars=Palette.light
        bars.isAppearanceLightNavigationBars=Palette.light
    }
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
        Surface(color=night,contentColor=ink,modifier=Modifier.fillMaxSize().then(if(drawer.isOpen) Modifier.clearAndSetSemantics {} else Modifier)) {
            Box(Modifier.safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
                Column(Modifier.widthIn(max=640.dp).fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(page==Page.CHAT) {
                            CircleKey("menu",tr(R.string.msg_menu_77)) { focus.clearFocus();scope.launch { drawer.open() } }
                            Text("TVAI",fontWeight=FontWeight.Bold,fontSize=20.sp)
                            Row(Modifier.weight(1f).padding(horizontal=10.dp).heightIn(min=48.dp).clip(CircleShape)
                                .clickable { vm.page=Page.DEVICES },verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally)) {
                                val indicator by androidx.compose.animation.animateColorAsState(if(live.ready) mint else soft,label="connection")
                                Glyph("tv",indicator,16,label=if(live.ready) tr(R.string.msg_ligacao_confirmada_738) else tr(R.string.msg_sem_ligacao_620))
                                Text(vm.tv?.name?:tr(R.string.msg_ligar_televisao_79),Modifier.weight(1f,false),maxLines=1,overflow=TextOverflow.Ellipsis,
                                    fontSize=13.sp,color=if(live.ready) mint else soft)
                                Glyph("chevron",soft,14)
                            }
                            if(vm.timer.at>0) CircleKey("clock",tr(R.string.msg_temporizador_8),tint=mint,diameter=40){vm.page=Page.TIMER}
                            CircleKey("edit",tr(R.string.msg_nova_conversa_80)) { vm.openChat() }
                        } else {
                            CircleKey("back",tr(R.string.msg_voltar_a_conversa_81)) { back() }
                            Text(page.label,Modifier.weight(1f),fontSize=19.sp,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)
                            if (page == Page.LIBRARY) CircleKey("gear",tr(R.string.msg_configurar_catalogo_82)) { vm.page=Page.SETUP }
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
                            Page.HISTORY -> Column {Box(Modifier.weight(1f)){History(vm)};HistoryBanner(store)}
                            Page.PREMIUM -> Premium(store)
                            Page.SHORTCUTS,Page.PICKS,Page.TOOLS,Page.MOVIE,Page.ROUTINES,Page.POWER,Page.TOUCH,Page.SCENES -> QuickTools(vm,live)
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
        if (vm.asking) Confirm(tr(R.string.msg_enviar_ok_a_televisao_83),tr(R.string.msg_verifique_a_selecao_na_tv_ok_pode_co_84),{ vm.answer(false) }) { vm.answer(true) }
        if (vm.pairing != null) PinDialog(vm)
    }
}

@Composable fun Progress(vm: Assistant) {
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(17.dp),strokeWidth=2.dp)
        Text(vm.busy,Modifier.padding(start=12.dp).weight(1f),fontSize=14.sp,color=lilac)
        TextButton(onClick=vm::cancel) { Text(tr(R.string.msg_cancelar_85)) }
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
            .putExtra(RecognizerIntent.EXTRA_PROMPT,tr(R.string.msg_diga_um_comando_para_a_tv_86))
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,Language.voice.ifBlank{Language.tag})
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
        runCatching { voice.launch(intent) }.onFailure { vm.notice = tr(R.string.msg_reconhecimento_de_voz_indisponivel_n_87) }
    }
    fun send() {
        if (vm.draft.isBlank() || vm.busy.isNotEmpty()) return
        focus.clearFocus()
        vm.submit()
    }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (lines.isEmpty()) {
                val live by vm.state.collectAsState()
                Home(vm,live)
            } else {
                val list = rememberLazyListState()
                // Keep the lazy interval count and its scroll target on the same Compose snapshot.
                val partial=vm.partial
                val last=lines.lastIndex + if(partial.isNotBlank()) 1 else 0
                LaunchedEffect(lines.lastOrNull(),keyboard,partial) { list.scrollToItem(last) }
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
                                    val ask = episode!=null && line.text.endsWith(tr(R.string.msg_info_ndiga_abre_esse_para_ver_393,""))
                                    if(vm.events.isNotEmpty()) vm.events.forEach { EventChoice(vm,it) }
                                    else if (movie != null || episode != null) {
                                        if(movie!=null) PickCard(vm,movie)
                                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=6.dp),
                                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                            if (ask && movie==null) AssistChip(onClick={ vm.submit("Abre esse",display=tr(R.string.msg_abrir_na_tv_100)) },label={ Text(tr(R.string.msg_abrir_na_tv_100)) })
                                            if (movie != null) {
                                                val series = movie.kind == "tv"
                                                AssistChip(onClick={ vm.submit(if (series) "Sugere outra série" else "Sugere outro filme",display=if(series) tr(R.string.msg_outra_serie_101) else tr(R.string.msg_outro_filme_102)) },
                                                    label={ Text(if (series) tr(R.string.msg_outra_serie_101) else tr(R.string.msg_outro_filme_102)) })
                                                AssistChip(onClick={ vm.updateTaste(vm.taste.like(movie)) },
                                                    label={ Text(if (movie.preferenceId in vm.taste.likes) tr(R.string.msg_favorito_103) else tr(R.string.msg_favoritar_104)) })
                                            }
                                            if (episode != null && !ask) {
                                                AssistChip(onClick={ vm.submit("Tenta de novo",display=tr(R.string.msg_tentar_outra_ligacao_106)) },label={ Text(tr(R.string.msg_tentar_outra_ligacao_106)) })
                                                AssistChip(onClick={ vm.submit("Próximo episódio",display=tr(R.string.msg_proximo_episodio_107)) },label={ Text(tr(R.string.msg_proximo_108)) })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (partial.isNotBlank()) item { Text(markdown(partial),lineHeight=25.sp) }
                }
            }
        }
        if (vm.busy.isNotEmpty()) Progress(vm)
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=14.dp).clip(RoundedCornerShape(31.dp))
            .background(panel).border(1.dp,edge,RoundedCornerShape(31.dp)).padding(8.dp),
            verticalAlignment=Alignment.CenterVertically) {
            CircleKey("plus",tr(R.string.msg_anexos_109),diameter=42) { focus.clearFocus();attachments=true }
            BasicTextField(vm.draft,{ vm.draft = it.take(1000) },Modifier.weight(1f).padding(start=12.dp,end=8.dp),
                textStyle=TextStyle(color=ink,fontSize=16.sp,lineHeight=22.sp),cursorBrush=SolidColor(lilac),
                maxLines=4,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
                keyboardActions=KeyboardActions(onSend={ send() }),
                decorationBox={ inner ->
                    Box { if (vm.draft.isEmpty()) Text(tr(R.string.msg_pergunte_ao_tvai_110),fontSize=16.sp,color=soft); inner() }
                })
            when {
                vm.busy.isNotBlank() -> CircleKey("stop",tr(R.string.msg_parar_111),lilac,night,46) { vm.cancel() }
                vm.draft.isNotBlank() -> CircleKey("send",tr(R.string.msg_enviar_112),lilac,night,46) { send() }
                else -> CircleKey("mic",tr(R.string.msg_ditar_comando_113),lilac,night,46) { speak() }
            }
        }
    }
}
