package pt.aitv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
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

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun Confirm(title: String, body: String, dismiss: () -> Unit, yes: () -> Unit) {
    AlertDialog(onDismissRequest=dismiss,title={ Text(title) },text={ Text(body) },
        dismissButton={ TextButton(onClick=dismiss) { Text(tr(R.string.msg_cancelar_85)) } },
        confirmButton={ TextButton(onClick=yes) { Text(tr(R.string.msg_confirmar_114)) } })
}

@Composable fun PinDialog(vm: Assistant) {
    var code by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=vm::stopPairing,title={ Text(tr(R.string.msg_emparelhar_televisao_115)) },
        text={ Column(verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if (vm.awaitingPin) {
                Hint(tr(R.string.msg_introduza_os_seis_caracteres_apresen_116, vm.pairing?.name))
                Field(code,tr(R.string.msg_codigo_da_tv_117)) { code=it.uppercase().filter { c -> c in "0123456789ABCDEF" }.take(6) }
            } else {
                CircularProgressIndicator()
                Hint(vm.stage)
            }
        } },
        dismissButton={ TextButton(onClick=vm::stopPairing) { Text(tr(R.string.msg_cancelar_85)) } },
        confirmButton={ TextButton(enabled=vm.awaitingPin && code.length==6,onClick={ vm.pin(code) }) { Text(tr(R.string.msg_emparelhar_118)) } })
}

@Composable fun Devices(vm: Assistant) {
    var ip by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf<Tv?>(null) }
    var advanced by remember { mutableStateOf(false) }
    val live by vm.state.collectAsState()
    SheetColumn {
        if (vm.devices.isNotEmpty()) {
            Section(tr(R.string.msg_emparelhadas_119))
            vm.devices.forEach { device ->
                Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.select(device) }
                    .padding(14.dp,10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Glyph("tv",if (device == vm.tv) lilac else soft)
                    Column(Modifier.weight(1f).padding(horizontal=13.dp)) {
                        Text(device.name,fontWeight=FontWeight.SemiBold)
                        Hint(device.host + if (device != vm.tv) "" else if (live.ready) tr(R.string.msg_ligada_120) else tr(R.string.msg_selecionada_121))
                    }
                    CircleKey("trash",tr(R.string.msg_esquecer_televisao_122),tint=danger) { remove=device }
                }
            }
        }
        Section(tr(R.string.msg_na_mesma_rede_wi_fi_123))
        if (vm.diagnosis.isNotEmpty()) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(vm.diagnosis,color=danger,fontSize=14.sp)
            }
        }
        Hint(tr(R.string.msg_ligue_a_android_tv_ou_google_tv_e_es_124))
        if (vm.available.isEmpty() && vm.devices.isEmpty()) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp)
            Text(tr(R.string.msg_a_procurar_televisoes_125),color=lilac)
        }
        vm.available.forEach { t ->
            Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.startPairing(t) }.padding(16.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(t.name); Hint(t.host) }
                Text(tr(R.string.msg_emparelhar_118),color=lilac,fontSize=14.sp)
            }
        }
        TextButton(onClick={ advanced = !advanced }) { Text(tr(R.string.msg_opcoes_avancadas_126)) }
        if (advanced) {
        Field(ip,tr(R.string.msg_endereco_ip_da_televisao_127)) { ip=it.filter { c -> c.isDigit() || c=='.' }.take(15) }
        Primary(tr(R.string.msg_emparelhar_por_ip_128),ip.isNotEmpty()) { vm.startPairing(Tv("TV · $ip",ip)) }
        }
    }
    remove?.let { tv -> Confirm(tr(R.string.msg_esquecer_tv_name_130, tv.name),tr(R.string.msg_para_voltar_a_ligar_sera_necessario_131),{ remove=null }) {
        vm.forget(tv); remove=null
    } }
}

@Composable fun SettingsScreen(vm: Assistant) {
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(vm.config) }
    SheetColumn {
        Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.page=Page.DEVICES }.padding(18.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Glyph("tv",lilac)
            Text(tr(R.string.msg_televisoes_11),Modifier.weight(1f).padding(start=12.dp))
            Glyph("right",soft,18)
        }
        Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.page=Page.SETUP }.padding(18.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Glyph("library",lilac)
            Text(tr(R.string.msg_catalogo_e_memoria_10),Modifier.weight(1f).padding(start=12.dp))
            Glyph("right",soft,18)
        }
        MenuRow("star",Page.PREMIUM.label){vm.page=Page.PREMIUM}
        Export(vm)
        Appearance()
        Section(tr(R.string.msg_fornecedor_de_ia_132))
        Column(Modifier.fillMaxWidth().clip(cardShape).background(panel)) {
            Provider.entries.forEach { p ->
                Row(Modifier.fillMaxWidth().clickable { if (config.provider != p) config = Config(p,model=p.model,base=p.base) }
                    .padding(horizontal=16.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(p.label,Modifier.weight(1f))
                    if (p == config.provider) Glyph("check",lilac,20)
                }
            }
        }
        if (config.provider == Provider.LOCAL) {
            Hint(tr(R.string.msg_interpreta_comandos_basicos_em_portu_133))
        } else {
            Hint(tr(R.string.msg_ao_guardar_autoriza_o_envio_do_pedid_134))
            if (config.provider == Provider.CUSTOM)
                Field(config.base,tr(R.string.msg_url_base_https_incluindo_v1_135)) { config=config.copy(base=it) }
            Field(config.model,tr(R.string.msg_modelo_136)) { config=config.copy(model=it.trim()) }
            Field(config.key,tr(R.string.msg_chave_da_api_137),secret=true) { config=config.copy(key=it.trim()) }
            var report by remember(config) { mutableStateOf("") }
            var testing by remember { mutableStateOf(false) }
            OutlinedButton(enabled=config.valid() && !testing,onClick={
                val candidate = config
                testing = true
                scope.launch {
                    try {
                        val answer = Agent.probe(candidate)
                        if (config == candidate) report = answer
                    } finally { testing = false }
                }
            }) { Text(if (testing) tr(R.string.msg_a_testar_138) else tr(R.string.msg_testar_ligacao_a_api_139)) }
            if (report.isNotEmpty()) Text(report,color=lilac)
            Hint(tr(R.string.msg_o_teste_envia_um_pedido_curto_sem_hi_140))
        }
        Primary(tr(R.string.msg_guardar_definicoes_141)) { vm.saveConfig(config) }
        Section(tr(R.string.msg_privacidade_142))
        Hint(tr(R.string.msg_o_historico_e_as_chaves_sao_cifrados_143))
        Text("TVAI · "+BuildConfig.VERSION_NAME,color=soft,fontSize=13.sp)
    }
}

@Composable fun History(vm: Assistant) {
    var confirming by remember { mutableStateOf(false) }
    SheetColumn {
        Primary(tr(R.string.msg_nova_conversa_80),vm.busy.isEmpty()) { vm.openChat() }
        if (vm.chats.all { it.lines.isEmpty() }) Hint(tr(R.string.msg_as_suas_conversas_ficam_guardadas_ne_145))
        else {
            vm.chats.forEachIndexed { index,c ->
                if (c.lines.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(cardShape).background(panel)
                    .clickable { vm.openChat(index) }.padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(c.lines.first().text,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium)
                    Hint("${c.lines.size} mensagens" + if (index == 0) tr(R.string.msg_atual_146) else "")
                }
            }
            TextButton(onClick={ confirming=true }) { Text(tr(R.string.msg_apagar_historico_147),color=danger) }
        }
    }
    if (confirming) Confirm(tr(R.string.msg_apagar_todas_as_conversas_148),tr(R.string.msg_esta_acao_e_permanente_149),{ confirming=false }) {
        vm.clearChats(); confirming=false
    }
}

@Composable fun Timers(vm: Assistant) {
    val context = LocalContext.current
    var value by remember { mutableStateOf("30") }
    val timer = vm.timer
    val live by vm.state.collectAsState()
    SheetColumn {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(panel).padding(24.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Glyph("moon",lilac,34)
            if (timer.at > 0) {
                var left by remember(timer.at) { mutableStateOf(0L) }
                LaunchedEffect(timer.at) { while (true) { left=((timer.at-System.currentTimeMillis())/1000).coerceAtLeast(0); delay(1000) } }
                Text("%02d:%02d:%02d".format(left/3600,left%3600/60,left%60),style=heroFont,fontSize=37.sp)
                Hint("${timer.name}  ·  ${timer.time}" + if (timer.exact) "" else tr(R.string.msg_hora_aproximada_538))
                Hint(if (timer.onTv) tr(R.string.msg_agendado_na_televisao_150) else tr(R.string.msg_agendado_no_telemovel_151))
                TextButton(onClick={ vm.action("cancel_shutdown") }) { Text(tr(R.string.msg_cancelar_temporizador_152),color=danger) }
            } else {
                Text(tr(R.string.msg_desligar_a_televisao_153),fontSize=21.sp,fontWeight=FontWeight.SemiBold)
                Hint(tr(R.string.msg_sem_temporizador_ativo_154))
            }
        }
        if (timer.note.isNotEmpty()) Hint(timer.note)
        Section(tr(R.string.msg_desligar_daqui_a_155))
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(15,30,45,60).forEach { m ->
                val selected = m.toString() == value
                Box(Modifier.weight(1f).clip(cardShape).background(if (selected) lilac else panel)
                    .clickable { value=m.toString() }.padding(vertical=14.dp),contentAlignment=Alignment.Center) {
                    Text(if (m == 60) "1 h" else "$m min",fontSize=14.sp,color=if (selected) night else ink)
                }
            }
        }
        Field(value,tr(R.string.msg_minutos_1_a_1440_156),number=true) { value=it.filter(Char::isDigit).take(4) }
        if (!live.energy) ConnectionHint(vm,live)
        else {
            Primary(if (timer.at > 0) tr(R.string.msg_alterar_temporizador_157) else tr(R.string.msg_iniciar_temporizador_158),
            (value.toIntOrNull() ?: 0) in 1..1440 && vm.busy.isEmpty()) { vm.action("schedule_shutdown",value) }
            OutlinedButton(enabled=vm.busy.isEmpty(),onClick={
                val start=java.time.LocalTime.now().plusMinutes(30)
                android.app.TimePickerDialog(context,{ _,hour,minute ->
                    vm.action("clock_shutdown",java.time.LocalTime.of(hour,minute).toString())
                },start.hour,start.minute,android.text.format.DateFormat.is24HourFormat(context)).show()
            }) {Text(tr(R.string.clock_alarm))}
        }
        Hint(tr(R.string.msg_mantenha_o_telemovel_na_mesma_rede_w_159))
        if (Build.VERSION.SDK_INT >= 31 && !vm.alarm.precise) {
            Hint(tr(R.string.msg_o_android_pode_atrasar_alarmes_sem_a_160))
            OutlinedButton(onClick={ runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }.onFailure { vm.notice=tr(R.string.msg_esta_definicao_nao_esta_disponivel_161) } }) { Text(tr(R.string.msg_permitir_alarmes_exatos_162)) }
        }
    }
}

@Composable fun Remote(vm: Assistant, live: TvState) {
    fun key(k: Button) = vm.action("press_key",k.name)
    if(!live.keys && !live.links) {SheetColumn{ConnectionHint(vm,live)};return}
    val d = LocalConfiguration.current.screenWidthDp
    val pad = if (d < 360) 180 else 208
    SheetColumn {
        if(live.keys){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            CircleKey("back",tr(R.string.msg_voltar_163),panel) { key(Button.BACK) }
            CircleKey("home",tr(R.string.msg_inicio_164),panel) { key(Button.HOME) }
            CircleKey("menu",tr(R.string.msg_menu_77),panel) { key(Button.MENU) }
            if(live.energy) CircleKey("power",if (live.on == false) tr(R.string.msg_ligar_165) else tr(R.string.msg_desligar_166),if(Palette.light) Color(0xFFFFE6E8) else Color(0xFF3B232B),danger) {
                key(if (live.on == false) Button.ON else Button.OFF)
            }
        }
        MenuRow("touch",Page.TOUCH.label){vm.page=Page.TOUCH}
        Box(Modifier.align(Alignment.CenterHorizontally).size(pad.dp).background(panel,CircleShape)
            .border(1.dp,edge,CircleShape).padding(4.dp)) {
            @Composable fun arrow(alignment: Alignment, angle: Float,k: Button) {
                Box(Modifier.align(alignment)) { CircleKey("chevron",k.label,diameter=54,angle=angle) { key(k) } }
            }
            arrow(Alignment.TopCenter,180f,Button.UP)
            arrow(Alignment.BottomCenter,0f,Button.DOWN)
            arrow(Alignment.CenterStart,90f,Button.LEFT)
            arrow(Alignment.CenterEnd,-90f,Button.RIGHT)
            Box(Modifier.align(Alignment.Center).size(72.dp).clip(CircleShape).background(lilac)
                .clickable { key(Button.OK) },contentAlignment=Alignment.Center) { Text(tr(R.string.msg_ok_168),color=night,fontWeight=FontWeight.Bold,fontSize=20.sp) }
        }
        if(live.sound) Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).padding(6.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
            CircleKey("minus",tr(R.string.msg_baixar_volume_169)) { key(Button.SOFTER) }
            Text(tr(R.string.msg_volume_644)+"  ${live.volume ?: "—"}",fontWeight=FontWeight.Medium)
            CircleKey("plus",tr(R.string.msg_aumentar_volume_171)) { key(Button.LOUDER) }
            CircleKey("mute",tr(R.string.msg_silenciar_ou_ativar_som_172),tint=if (live.muted == true) lilac else ink) { key(Button.MUTE) }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
            CircleKey("fast",tr(R.string.msg_retroceder_173),panel,angle=180f) { key(Button.REWIND) }
            CircleKey("play",tr(R.string.msg_reproduzir_174),panel) { key(Button.PLAY) }
            CircleKey("pause",tr(R.string.msg_pausa_175),panel) { key(Button.PAUSE) }
            CircleKey("fast",tr(R.string.msg_avancar_176),panel) { key(Button.FORWARD) }
        }
        }
        if(live.ime) MenuRow("edit",Page.TYPE.label){vm.page=Page.TYPE}
        if(live.links) Streaming.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                pair.forEach { app ->
                    Box(Modifier.weight(1f).clip(cardShape).background(panel).clickable { vm.action("launch_app",app.label) }
                        .padding(vertical=14.dp),contentAlignment=Alignment.Center) {
                        Text(app.label,color=if (live.app == app.pkg) mint else ink,fontWeight=FontWeight.Medium)
                    }
                }
            }
        }
    }
}
