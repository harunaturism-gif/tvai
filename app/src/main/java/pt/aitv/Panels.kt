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
        dismissButton={ TextButton(onClick=dismiss) { Text("Cancelar") } },
        confirmButton={ TextButton(onClick=yes) { Text("Confirmar") } })
}

@Composable fun PinDialog(vm: Assistant) {
    var code by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=vm::stopPairing,title={ Text("Emparelhar televisão") },
        text={ Column(verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if (vm.awaitingPin) {
                Hint("Introduza os seis caracteres apresentados em ${vm.pairing?.name}.")
                Field(code,"Código da TV") { code=it.uppercase().filter { c -> c in "0123456789ABCDEF" }.take(6) }
            } else {
                CircularProgressIndicator()
                Hint(vm.stage)
            }
        } },
        dismissButton={ TextButton(onClick=vm::stopPairing) { Text("Cancelar") } },
        confirmButton={ TextButton(enabled=vm.awaitingPin && code.length==6,onClick={ vm.pin(code) }) { Text("Emparelhar") } })
}

@Composable fun Devices(vm: Assistant) {
    var ip by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf<Tv?>(null) }
    var code by remember(vm.tv) { mutableStateOf("") }
    val live by vm.state.collectAsState()
    SheetColumn {
        if (vm.devices.isNotEmpty()) {
            Section("Emparelhadas")
            vm.devices.forEach { device ->
                Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.select(device) }
                    .padding(14.dp,10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Glyph("tv",if (device == vm.tv) lilac else soft)
                    Column(Modifier.weight(1f).padding(horizontal=13.dp)) {
                        Text(device.name,fontWeight=FontWeight.SemiBold)
                        Hint(device.host + if (device != vm.tv) "" else if (live.ready) " · Ligada" else " · Selecionada")
                    }
                    CircleKey("trash","Esquecer televisão",tint=danger) { remove=device }
                }
            }
        }
        Section("Na mesma rede Wi-Fi")
        Hint("Beta 0.4 · Não precisa de instalar nada na TV para emparelhar.")
        if (vm.diagnosis.isNotEmpty()) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(vm.diagnosis,color=danger,fontSize=14.sp)
            }
        }
        Hint("Ligue a Android TV ou Google TV e escolha-a para receber um código de emparelhamento.")
        if (vm.found.isEmpty()) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp)
            Text("A procurar televisões…",color=lilac)
        }
        vm.found.forEach { t ->
            Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.startPairing(t) }.padding(16.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(t.name); Hint(t.host) }
                Text("Emparelhar",color=lilac,fontSize=14.sp)
            }
        }
        Field(ip,"Endereço IP da televisão") { ip=it.filter { c -> c.isDigit() || c=='.' }.take(15) }
        Primary("Emparelhar por IP",ip.isNotEmpty()) { vm.startPairing(Tv("TV · $ip",ip)) }
        vm.tv?.let { tv ->
            Section("Complemento")
            Hint("Opcional. Instale o AI TV Companion na televisão selecionada. Ative o serviço e copie o código privado.")
            if (tv.extra.isNotEmpty()) {
                Text("Código guardado",color=mint)
                OutlinedButton(onClick={ vm.extra(tv,"") }) { Text("Remover código") }
            }
            Field(code,"Código de 32 caracteres",secret=true) {
                code=it.uppercase().filter { c -> c in "0123456789ABCDEF" }.take(32)
            }
            Primary("Validar complemento",Bridge.valid(code)) { vm.extra(tv,code) }
        }
        BluetoothPanel(vm)
    }
    remove?.let { tv -> Confirm("Esquecer ${tv.name}?","Para voltar a ligar será necessário um novo código.",{ remove=null }) {
        vm.forget(tv); remove=null
    } }
}

@SuppressLint("MissingPermission")
@Composable private fun BluetoothPanel(vm: Assistant) {
    if (Build.VERSION.SDK_INT < 28) return
    val bt = vm.bt ?: return
    val ctx = LocalContext.current
    val status by bt.status.collectAsState()
    var list by remember { mutableStateOf(emptyList<android.bluetooth.BluetoothDevice>()) }
    fun devices() {
        list = runCatching { bt.bonded() }.getOrDefault(emptyList())
        if (list.isEmpty()) vm.notice="Sem dispositivos Bluetooth emparelhados."
    }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) devices() }
    Section("Bluetooth")
    Hint("Alternativa para teclas básicas em primeiro plano. Emparelhe primeiro a TV no Android. Requer suporte a teclado HID.")
    OutlinedButton(onClick={
        if (Build.VERSION.SDK_INT >= 31) permit.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        else devices()
    }) { Text("Mostrar dispositivos emparelhados") }
    TextButton(onClick={ runCatching { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }) { Text("Abrir Bluetooth do Android") }
    list.forEach { d -> TextButton(onClick={ bt.start(d) }) { Text(d.name ?: "Dispositivo Bluetooth") } }
    if (status.isNotEmpty()) {
        Hint(status)
        TextButton(onClick={ bt.close() }) { Text("Terminar sessão Bluetooth") }
    }
}

@Composable fun SettingsScreen(vm: Assistant) {
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(vm.config) }
    SheetColumn {
        Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.page=Page.DEVICES }.padding(18.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Glyph("tv",lilac)
            Text("Televisões e Bluetooth",Modifier.weight(1f).padding(start=12.dp))
            Glyph("right",soft,18)
        }
        Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).clickable { vm.page=Page.SETUP }.padding(18.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Glyph("library",lilac)
            Text("Catálogo e memória",Modifier.weight(1f).padding(start=12.dp))
            Glyph("right",soft,18)
        }
        Section("Fornecedor de IA")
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
            Hint("Interpreta comandos básicos em português e inglês no telemóvel. Não precisa de chave nem de internet.")
        } else {
            Hint("Ao guardar, autoriza o envio do pedido, contexto recente, sugestões do catálogo e resultados das ações a este fornecedor. Nunca enviamos imagens. O serviço pode ter custos.")
            if (config.provider == Provider.CUSTOM)
                Field(config.base,"URL base HTTPS, incluindo /v1") { config=config.copy(base=it) }
            Field(config.model,"Modelo") { config=config.copy(model=it.trim()) }
            Field(config.key,"Chave da API",secret=true) { config=config.copy(key=it.trim()) }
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
            }) { Text(if (testing) "A testar…" else "Testar ligação à API") }
            if (report.isNotEmpty()) Text(report,color=lilac)
            Hint("O teste envia um pedido curto sem histórico e não controla a TV. Pode ter custo.")
        }
        Primary("Guardar definições") { vm.saveConfig(config) }
        Section("Privacidade")
        Hint("O histórico e as chaves são cifrados no dispositivo. O ditado usa o serviço de voz do Android, que pode recorrer à internet.")
        Text("AI TV Assistant   ·   Beta 0.4",color=soft,fontSize=13.sp)
    }
}

@Composable fun History(vm: Assistant) {
    var confirming by remember { mutableStateOf(false) }
    SheetColumn {
        Primary("Nova conversa",vm.busy.isEmpty()) { vm.openChat() }
        if (vm.chats.all { it.lines.isEmpty() }) Hint("As suas conversas ficam guardadas neste telemóvel.")
        else {
            vm.chats.forEachIndexed { index,c ->
                if (c.lines.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(cardShape).background(panel)
                    .clickable { vm.openChat(index) }.padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(c.lines.first().text,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium)
                    Hint("${c.lines.size} mensagens" + if (index == 0) "  ·  Atual" else "")
                }
            }
            TextButton(onClick={ confirming=true }) { Text("Apagar histórico",color=danger) }
        }
    }
    if (confirming) Confirm("Apagar todas as conversas?","Esta ação é permanente.",{ confirming=false }) {
        vm.clearChats(); confirming=false
    }
}

@Composable fun Timers(vm: Assistant) {
    val context = LocalContext.current
    var value by remember { mutableStateOf("30") }
    val timer = vm.timer
    SheetColumn {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(panel).padding(24.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Glyph("moon",lilac,34)
            if (timer.at > 0) {
                var left by remember(timer.at) { mutableStateOf(0L) }
                LaunchedEffect(timer.at) { while (true) { left=((timer.at-System.currentTimeMillis())/1000).coerceAtLeast(0); delay(1000) } }
                Text("%02d:%02d:%02d".format(left/3600,left%3600/60,left%60),style=heroFont,fontSize=37.sp)
                Hint("${timer.name}  ·  ${timer.time}" + if (timer.exact) "" else " (aprox.)")
                Hint(if (timer.onTv) "Agendado na televisão" else "Agendado no telemóvel")
                TextButton(onClick={ vm.action("cancel_shutdown") }) { Text("Cancelar temporizador",color=danger) }
            } else {
                Text("Desligar a televisão",fontSize=21.sp,fontWeight=FontWeight.SemiBold)
                Hint("Sem temporizador ativo")
            }
        }
        if (timer.note.isNotEmpty()) Hint(timer.note)
        Section("Desligar daqui a")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(15,30,45,60).forEach { m ->
                val selected = m.toString() == value
                Box(Modifier.weight(1f).clip(cardShape).background(if (selected) lilac else panel)
                    .clickable { value=m.toString() }.padding(vertical=14.dp),contentAlignment=Alignment.Center) {
                    Text(if (m == 60) "1 h" else "$m min",fontSize=14.sp,color=if (selected) night else ink)
                }
            }
        }
        Field(value,"Minutos (1 a 1440)",number=true) { value=it.filter(Char::isDigit).take(4) }
        if (vm.tv == null) Primary("Ligar televisão") { vm.page=Page.DEVICES }
        else Primary(if (timer.at > 0) "Alterar temporizador" else "Iniciar temporizador",
            (value.toIntOrNull() ?: 0) in 1..1440 && vm.busy.isEmpty()) { vm.action("schedule_shutdown",value) }
        Hint("Sem o complemento, mantenha o telemóvel na mesma rede Wi-Fi. A TV tem de aceitar o comando de suspensão.")
        if (Build.VERSION.SDK_INT >= 31 && !vm.alarm.precise) {
            Hint("O Android pode atrasar alarmes sem acesso à hora exata.")
            OutlinedButton(onClick={ runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }.onFailure { vm.notice="Esta definição não está disponível." } }) { Text("Permitir alarmes exatos") }
        }
    }
}

@Composable fun Remote(vm: Assistant, live: TvState) {
    fun key(k: Button) = vm.action("press_key",k.name)
    val d = LocalConfiguration.current.screenWidthDp
    val pad = if (d < 360) 180 else 208
    SheetColumn {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            CircleKey("back","Voltar",panel) { key(Button.BACK) }
            CircleKey("home","Início",panel) { key(Button.HOME) }
            CircleKey("menu","Menu",panel) { key(Button.MENU) }
            CircleKey("power",if (live.on == false) "Ligar" else "Suspender",Color(0xFF3B232B),danger) {
                key(if (live.on == false) Button.ON else Button.OFF)
            }
        }
        if (live.on == null) TextButton(onClick={ key(Button.ON) },modifier=Modifier.align(Alignment.End)) { Text("Tentar ligar TV") }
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
                .clickable { key(Button.OK) },contentAlignment=Alignment.Center) { Text("OK",color=night,fontWeight=FontWeight.Bold,fontSize=20.sp) }
        }
        Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).padding(6.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
            CircleKey("minus","Baixar volume") { key(Button.SOFTER) }
            Text("Volume  ${live.volume ?: "—"}",fontWeight=FontWeight.Medium)
            CircleKey("plus","Aumentar volume") { key(Button.LOUDER) }
            CircleKey("mute","Silenciar ou ativar som",tint=if (live.muted == true) lilac else ink) { key(Button.MUTE) }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
            CircleKey("fast","Retroceder",panel,angle=180f) { key(Button.REWIND) }
            CircleKey("play","Reproduzir",panel) { key(Button.PLAY) }
            CircleKey("pause","Pausa",panel) { key(Button.PAUSE) }
            CircleKey("fast","Avançar",panel) { key(Button.FORWARD) }
        }
        Streaming.entries.chunked(2).forEach { pair ->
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
