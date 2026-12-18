package pt.aitv

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlin.math.abs
import org.json.*

internal val defaults=listOf(Page.REMOTE,Page.TIMER,Page.TYPE,Page.CAST,Page.LIBRARY,Page.POWER)
internal val tools=defaults+listOf(Page.MOVIE,Page.ROUTINES,Page.PICKS,Page.SCENES,Page.TOUCH,Page.MIRROR,Page.DEVICES)
internal data class Shortcuts(
    val home:List<Page> = defaults,
    val apps:List<Streaming> = listOf(Streaming.NETFLIX,Streaming.YOUTUBE),
    val saved:Map<String,String> = emptyMap(),
    val cinema:String="Abre Netflix"
) {
    fun encode()=JSONObject().put("home",JSONArray(home.map{it.name})).put("apps",JSONArray(apps.map{it.name}))
        .put("saved",JSONObject(saved)).put("cinema",cinema).toString()
    companion object {
        fun read(raw:String)=runCatching {
            val root=JSONObject(raw)
            fun list(key:String)=root.getJSONArray(key).let { array -> List(array.length()){array.getString(it)} }
            val saved=root.getJSONObject("saved")
            Shortcuts(list("home").map(Page::valueOf).filter{it in tools}.distinct().take(6),
                list("apps").map(Streaming::valueOf).distinct(),saved.keys().asSequence().take(30).associateWith { saved.getString(it) },root.getString("cinema"))
        }.getOrDefault(Shortcuts())
    }
}
internal val TvState.keys get()=ready && features and 2!=0
internal val TvState.links get()=ready && features and 512!=0
internal val TvState.ime get()=ready && features and 4!=0
internal val TvState.energy get()=keys && features and 32!=0 && on!=null
internal val TvState.sound get()=keys && features and 64!=0
internal fun TvState.permits(a:Action)=when(a.op){
    "launch_app"-> links
    "power_off","power_on","schedule_shutdown"->energy
    "adjust_volume","mute","unmute"->sound
    "set_volume"->sound && volume!=null && a.arg.toIntOrNull()?.let {it in 0..max}==true
    "navigate","play","pause","close_app"->keys
    "cancel_shutdown"->true
    "input_text"->ime
    else->false
}
internal fun routine(value:String):List<Action> {
    if(value.isBlank() || value.length>400 || Planner.sensitive(value))return emptyList()
    val plan=Planner.plan(value)
    return plan.takeIf { commands -> commands.size<=10 && commands.all { a ->
        when(a.op){
            "launch_app"->Streaming.find(a.arg)!=null
            "schedule_shutdown"->a.arg.toIntOrNull() in 1..1440
            "set_volume"->a.arg.toIntOrNull() in 0..100
            "adjust_volume"->a.arg.toIntOrNull() in -10..10
            "navigate"->Button.entries.any { it.name==a.arg && it !in listOf(Button.ON,Button.OFF,Button.OK) }
            "pause","play","mute","unmute","power_off","cancel_shutdown","close_app"->true
            else->false
        }
    }} ?: emptyList()
}

internal fun pageCommand(raw:String):Page? {
    val q=plain(raw.trim().trimEnd('.','!')).replace(Regex("""^(?:abr[ea]|mostrar?|open|show|affiche|ouvre|offne|открои|покажи) (?:o |a |el |le |la |the |die |den )?"""),"")
    if(q.isBlank())return null
    val menu=Page.entries.filter { it !in listOf(Page.CHAT,Page.SEASON) }
    return menu.firstOrNull { q==plain(it.label) } ?: when(q){
        "remote","remote control","comando","controle remoto","mando","telecommande","fernbedienung","пульт"->Page.REMOTE
        "premium","tvai premium"->Page.PREMIUM
        "ia interna","ia local","local ai","offline ai","ia integrada","ia integree","lokale ki","встроенныи ии","qwen","gemini nano"->Page.MODEL
        "cast","google cast"->Page.CAST
        "movie night","modo cinema","noche de cine","soiree cinema","filmabend","киновечер"->Page.MOVIE
        "keyboard","teclado","clavier","tastatur","клавиатура"->Page.TYPE
        "routines","rotinas","rutinas","routinen","сценарии"->Page.ROUTINES
        "touchpad","gestos"->Page.TOUCH
        "scene finder","procurar episodio","buscar escena","chercher une scene","szenensuche","поиск сцены"->Page.SCENES
        "sleep timer","timer","temporizador","minuterie","таимер сна"->Page.TIMER
        "favorites","favoritos","favoris","favoriten","избранное"->Page.LIBRARY
        "power","energia","encendido","alimentation","ein/aus","питание"->Page.POWER
        else->null
    }
}
@Composable internal fun Appearance(){
    val ctx=LocalContext.current
    @Composable fun picker(title:String,options:List<String>,selection:Int,choose:(Int)->Unit){
        var open by remember{mutableStateOf(false)}
        Box {
            Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable{open=true}.padding(16.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Text(title,Modifier.weight(1f))
                Text(options[selection.coerceIn(0,options.lastIndex)],Modifier.weight(1f,false),color=lilac,fontSize=14.sp)
                Glyph("chevron",soft,15)
            }
            DropdownMenu(expanded=open,onDismissRequest={open=false}){
                options.forEachIndexed { index,name -> DropdownMenuItem(text={Text(name)},onClick={open=false;choose(index)}) }
            }
        }
    }
    val tags=listOf("")+Language.choices
    val labels=listOf(tr(R.string.msg_idioma_do_sistema_617))+Language.choices.map { id -> Locale.forLanguageTag(id).let { it.getDisplayName(it).replaceFirstChar { c->c.titlecase(it) } } }
    picker(tr(R.string.msg_idioma_616),labels,tags.indexOf(Language.manual)){Language.change(ctx,tags[it])}
    picker(tr(R.string.msg_idioma_da_voz_618),listOf(tr(R.string.msg_automatico_613))+labels.drop(1),tags.indexOf(Language.voice)){Language.setVoiceLanguage(ctx,tags[it])}
    picker(tr(R.string.msg_tema_612),listOf(tr(R.string.msg_automatico_613),tr(R.string.msg_claro_614),tr(R.string.msg_escuro_615)),Language.theme){Language.appearance(ctx,it)}
}

@Composable internal fun Home(vm:Assistant,live:TvState) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h=maxHeight
        val compact=h<470.dp
        val n=if(maxWidth>=540.dp) 3 else 2
        val narrow=maxWidth<370.dp || LocalDensity.current.fontScale>1.12f
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min=h).padding(18.dp,14.dp),
            verticalArrangement=Arrangement.Center) {
            if(!compact) Box(Modifier.align(Alignment.CenterHorizontally)){Hero(true)}
            Text(tr(R.string.msg_o_que_vamos_ver_88),style=heroFont,fontSize=if(compact) 23.sp else 28.sp,lineHeight=34.sp)
            Spacer(Modifier.height(6.dp))
            Hint(if(vm.tv==null) tr(R.string.msg_mude_de_televisao_no_topo_ou_procure_707) else tr(R.string.msg_escolha_uma_opcao_ou_escreva_uma_men_708))
            Spacer(Modifier.height(22.dp))
            vm.shortcuts.home.chunked(n).forEach { group ->
                Row(Modifier.fillMaxWidth().padding(vertical=4.dp).height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(9.dp)){
                    group.forEach { p ->
                        Row(Modifier.weight(1f).fillMaxHeight().heightIn(min=64.dp).clip(cardShape).background(panel)
                            .clickable {vm.page=p}.padding(if(narrow) 8.dp else 13.dp,14.dp),
                            horizontalArrangement=Arrangement.spacedBy(if(narrow) 5.dp else 10.dp),verticalAlignment=Alignment.CenterVertically){
                            Glyph(p.icon,if(p==Page.POWER) danger else lilac,if(narrow)18 else 21)
                            Text(if(p==Page.TYPE) tr(R.string.msg_teclado_660) else p.label,fontSize=if(narrow)13.sp else 14.sp,lineHeight=18.sp,fontWeight=FontWeight.Medium)
                        }
                    }
                    repeat(n-group.size){Spacer(Modifier.weight(1f))}
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={vm.page=Page.TOOLS}){Text(tr(R.string.msg_mais_ferramentas_656))}
                CircleKey("edit",tr(R.string.msg_editar_atalhos_610),tint=soft){vm.page=Page.SHORTCUTS}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                if(live.links) vm.shortcuts.apps.forEach { app -> SuggestionChip(onClick={vm.action("launch_app",app.label)},label={Text(app.label)}) }
                for(s in listOf(tr(R.string.msg_abre_a_netflix_91),tr(R.string.msg_escolhe_um_filme_para_mim_93),tr(R.string.msg_desliga_daqui_a_30_minutos_96))) SuggestionChip(onClick={vm.draft=s},label={Text(s)})
            }
        }
    }
}

@Composable internal fun ConnectionHint(vm:Assistant,live:TvState){
    Hint(if(live.ready) tr(R.string.msg_esta_funcionalidade_nao_foi_anunciad_685) else tr(R.string.msg_escolha_uma_televisao_para_usar_o_co_629))
    Primary(tr(R.string.msg_escolher_televisao_687)){vm.page=Page.DEVICES}
}

@Composable internal fun QuickTools(vm:Assistant,live:TvState) {
    val profile=vm.shortcuts
    SheetColumn {
        when(vm.page) {
            Page.TOOLS -> {
                for(p in tools+listOf(Page.MODEL,Page.SHORTCUTS)) MenuRow(p.icon,p.label){vm.page=p}
                val item=vm.chats.asSequence().mapNotNull{vm.picks.find(it.title)}.firstOrNull()
                if(item!=null){
                    Section(tr(R.string.msg_continuar_a_ver_648));Hint(tr(R.string.msg_ultimo_titulo_pedido_a_posicao_depen_649));PickCard(vm,item)
                }
            }
            Page.POWER -> {
                Section(vm.tv?.name ?: tr(R.string.msg_sem_televisao_selecionada_628))
                Text(when(live.on){true->tr(R.string.msg_televisao_ligada_619);false->tr(R.string.msg_desligada_695);else->tr(R.string.msg_estado_desconhecido_621)},color=lilac)
                if(live.energy) {
                    if(live.on==true) Primary(tr(R.string.msg_desligar_agora_625),vm.busy.isEmpty()){vm.action("power_off")}
                    else Primary(tr(R.string.msg_ligar_agora_624),vm.busy.isEmpty()){vm.action("power_on")}
                } else ConnectionHint(vm,live)
                Hint(tr(R.string.msg_o_fabricante_decide_se_a_televisao_e_623))
                if(live.energy) MenuRow("clock",Page.TIMER.label){vm.page=Page.TIMER}
                if(live.ready) {
                    Section(tr(R.string.msg_funcoes_da_televisao_626))
                    Hint(tr(R.string.msg_capacidades_anunciadas_pelo_disposit_627))
                    listOf(live.keys to tr(R.string.msg_comando_7),live.links to tr(R.string.msg_aplicacoes_631),live.ime to tr(R.string.msg_teclado_660),live.sound to tr(R.string.msg_volume_644),live.energy to tr(R.string.msg_energia_605))
                        .filter { it.first }.forEach {Text("✓  "+it.second)}
                    OutlinedButton(onClick={vm.action("get_screen_state")}){Text(tr(R.string.msg_verificar_ligacao_702))}
                }
            }
            Page.TOUCH -> {
                if(!live.keys) ConnectionHint(vm,live) else {
                    Hint(tr(R.string.msg_deslize_para_navegar_toque_para_sele_630))
                    val threshold=with(LocalDensity.current){32.dp.toPx()}
                    Box(Modifier.fillMaxWidth().height(270.dp).clip(cardShape).background(panel)
                        .pointerInput(live.keys) {
                            var d=Offset.Zero
                            detectDragGestures(onDragStart={d=Offset.Zero},onDragEnd={
                                if(d.getDistance()>=threshold) vm.action("navigate",gesture(d.x,d.y).name)
                            }) {change,move -> change.consume();d+=move}
                        }.clickable(onClickLabel="OK"){vm.action("navigate","OK")},contentAlignment=Alignment.Center){
                        Glyph("touch",lilac,48)
                    }
                    MenuRow("remote",tr(R.string.msg_comando_7)){vm.page=Page.REMOTE}
                }
            }
            Page.SHORTCUTS -> {
                Section(tr(R.string.msg_atalhos_do_inicio_655));Hint(tr(R.string.msg_escolha_ate_seis_atalhos_657))
                for(p in tools) {
                    val chosen=p in profile.home
                    Toggle(p.label,chosen) {
                        val pages=if(chosen) profile.home-p else profile.home+p
                        if(pages.size in 1..6) vm.saveShortcuts(profile.copy(home=pages)) else vm.notice=tr(R.string.msg_escolha_ate_seis_atalhos_657)
                    }
                }
                Section(tr(R.string.msg_aplicacoes_favoritas_632))
                for(app in Streaming.entries) Toggle(app.label,app in profile.apps) {
                    vm.saveShortcuts(profile.copy(apps=if(it) profile.apps+app else profile.apps-app))
                }
            }
            Page.ROUTINES -> {
                Section(tr(R.string.msg_comandos_favoritos_633))
                for((name,command) in profile.saved){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Text(name,fontWeight=FontWeight.SemiBold)
                            Hint(command)
                        }
                        if(routine(command).let {it.isNotEmpty() && it.all(live::permits)}) CircleKey("play",tr(R.string.msg_executar_636)){vm.runRoutine(name,command)}
                        CircleKey("trash",tr(R.string.msg_remover_637)){vm.saveShortcuts(profile.copy(saved=profile.saved-name))}
                    }
                }
                MenuRow("moon",tr(R.string.msg_modo_cinema_607)){vm.page=Page.MOVIE}
                Section(tr(R.string.msg_adicionar_comando_634))
                var name by remember { mutableStateOf("") }
                var cmd by remember { mutableStateOf("") }
                Field(name,tr(R.string.msg_nome_da_rotina_638)){name=it.take(45)}
                Field(cmd,tr(R.string.msg_escreva_um_comando_700)){cmd=it.take(400)}
                val plan=remember(cmd){routine(cmd)}
                if(cmd.isNotBlank()) Hint(plan.joinToString(" → ") {it.label+" "+it.arg}.ifEmpty{tr(R.string.msg_pedido_invalido_646)})
                Primary(tr(R.string.msg_guardar_635),name.isNotBlank() && plan.isNotEmpty() && profile.saved.size<30){
                    vm.saveShortcuts(profile.copy(saved=profile.saved+(name.trim() to cmd)));cmd="";name=""
                }
            }
            Page.MOVIE -> {
                Section(tr(R.string.msg_configurar_rotina_639))
                Hint(tr(R.string.msg_escolha_uma_aplicacao_e_defina_o_vol_641))
                var app by remember{mutableStateOf(Streaming.find(profile.cinema) ?: Streaming.NETFLIX)}
                var vol by remember{mutableStateOf(routine(profile.cinema).find{it.op=="set_volume"}?.arg.orEmpty())}
                var minutes by remember{mutableStateOf(routine(profile.cinema).find{it.op=="schedule_shutdown"}?.arg.orEmpty())}
                if(!live.links) ConnectionHint(vm,live) else {
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        for(a in Streaming.entries) FilterChip(a==app,{app=a},{Text(a.label)})
                    }
                    if(live.sound && live.volume!=null) Field(vol,tr(R.string.msg_volume_644)+" (0–"+live.max+")",number=true){vol=it.filter(Char::isDigit).take(3)}
                    if(live.energy) Field(minutes,tr(R.string.msg_minutos_1_a_1440_156),number=true){minutes=it.filter(Char::isDigit).take(4)}
                    val cmd="Abre "+app.label+(if(!live.sound || live.volume==null || vol.isBlank()) "" else ", volume $vol")+
                        (if(!live.energy || minutes.isBlank()) "" else ", desliga daqui a $minutes minutos")
                    val valid=(vol.isBlank() || vol.toIntOrNull() in 0..minOf(live.max,100)) && (minutes.isBlank() || minutes.toIntOrNull() in 1..1440) && routine(cmd).all{live.permits(it)}
                    Primary(tr(R.string.msg_executar_rotina_640),valid){ vm.saveShortcuts(profile.copy(cinema=cmd));vm.runRoutine(tr(R.string.msg_modo_cinema_607),cmd) }
                }
            }
            Page.PICKS, Page.SCENES -> {
                var query by remember {mutableStateOf("")}
                if(vm.page==Page.SCENES) {
                    Field(query,tr(R.string.msg_descreva_uma_cena_652)){query=it.take(240)}
                    Primary(tr(R.string.msg_procurar_episodio_464),query.isNotBlank()) {vm.browse(Page.SCENES,query)}
                } else {
                    Field(query,tr(R.string.msg_titulo_ou_descricao_653)){query=it.take(140)}
                    Primary(tr(R.string.msg_escolher_um_filme_484)){vm.browse(Page.PICKS,query)}
                    Primary(tr(R.string.msg_escolher_uma_serie_650)){vm.browse(Page.PICKS,query,true)}
                    OutlinedButton(onClick={vm.page=Page.PREFERENCES}){Text(tr(R.string.msg_as_minhas_subscricoes_654))}
                    if(vm.direct) Primary(tr(R.string.msg_onde_assistir_651),query.isNotBlank()){vm.browse(Page.LIBRARY,query)}
                    MenuRow("library",tr(R.string.msg_catalogo_9)){vm.page=Page.LIBRARY}
                }
            }
            else -> Unit
        }
    }
}

internal fun gesture(x:Float,y:Float)=if(abs(x)>abs(y)) {
    if(x>0) Button.RIGHT else Button.LEFT
} else if(y>0) Button.DOWN else Button.UP
