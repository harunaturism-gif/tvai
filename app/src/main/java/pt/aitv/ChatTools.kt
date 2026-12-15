package pt.aitv

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import kotlinx.coroutines.*

internal fun markdown(raw:String)=buildAnnotatedString {
    val s=raw.replace(Regex("(?m)^[-*] "),"• ").replace(Regex("(?m)^#{1,4} (.+)$"),"**$1**")
    var cursor=0
    for(m in Regex("""\*\*([^*\n]+)\*\*""").findAll(s)) {
        append(s.substring(cursor,m.range.first))
        withStyle(SpanStyle(fontWeight=FontWeight.Bold)) { append(m.groupValues[1]) }
        cursor=m.range.last+1
    }
    append(s.substring(cursor))
}

@Composable private fun MenuRow(icon:String,label:String,action:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(cardShape).clickable(onClick=action).padding(12.dp,13.dp),
        horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
        Glyph(icon,ink,20)
        Text(label, maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
@Composable internal fun SideMenu(vm:Assistant,close:()->Unit) {
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Field(q,"Pesquisar conversas"){q=it}
        Spacer(Modifier.height(12.dp))
        if(q.isBlank()) {
            MenuRow("edit","Nova conversa"){vm.openChat();close()}
            for(p in listOf(Page.LIBRARY,Page.DEVICES,Page.REMOTE,Page.TIMER,Page.MODEL,Page.PREFERENCES,Page.SETTINGS))
                MenuRow(p.icon,p.label){vm.page=p;close()}
            HorizontalDivider(color=edge,modifier=Modifier.padding(vertical=12.dp))
        }
        MenuRow("history","Histórico"){vm.page=Page.HISTORY;close()}
        vm.chats.forEachIndexed { i,t ->
            if(t.lines.any { plain(q) in plain(it.text) }) {
                Text(t.lines.first().text,Modifier.fillMaxWidth().clickable { vm.openChat(i);close() }.padding(12.dp),
                    fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis,color=soft)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Attachments(vm:Assistant,close:()->Unit) {
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=16.dp)) {
            for((name,kind) in listOf("Câmara" to "camera","Fotografias" to "cast_photo","Vídeos" to "cast_video","Áudio" to "cast_audio"))
                MenuRow(if(kind=="cast_video") "play" else "library",name) { vm.castKind=kind;close();vm.page=Page.CAST }
            HorizontalDivider(color=edge)
            for(p in listOf(Page.TYPE,Page.CAST,Page.MIRROR,Page.REMOTE,Page.TIMER))
                MenuRow(p.icon,p.label){close();vm.page=p}
        }
    }
}

@Composable internal fun PickCard(vm:Assistant,item:LibraryItem) {
    Row(Modifier.padding(top=14.dp).fillMaxWidth().clip(cardShape).background(panel).padding(12.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        CatalogArtwork(item,Modifier.width(88.dp).height(132.dp).clip(cardShape))
        Column(Modifier.weight(1f)) {
            Text(item.title,fontWeight=FontWeight.Bold,fontSize=18.sp)
            Hint(listOfNotNull(item.year.takeIf{it>0}?.toString(),item.genres.firstOrNull(),
                item.minutes.takeIf{it>0}?.let{"$it min"},item.rating.takeIf{it>0}?.let{"★ $it"}).joinToString(" · "))
            Hint(if(vm.picks.synced) item.where() else "Disponibilidade por confirmar")
            Button(onClick={vm.submit("Abre "+item.title,chosen=item)}) { Text("Abrir na TV") }
        }
    }
}
@Composable internal fun EventChoice(vm:Assistant,e:Event) {
    Column(Modifier.padding(top=10.dp).fillMaxWidth().clip(cardShape).background(panel)
        .clickable {vm.pickEpisode(e)}.padding(14.dp)) {
        Text(e.label,fontWeight=FontWeight.Medium)
        if(e.source=="TMDB") Text(e.description,maxLines=4,overflow=TextOverflow.Ellipsis,color=soft)
        Text(if(e.verified()!=null) "Abrir na Netflix ↗" else "Pesquisar série na TV ↗",color=lilac,fontSize=14.sp)
    }
}

@Composable internal fun Export(vm:Assistant) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val save=rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
        if(uri!=null) scope.launch {
            val text=vm.diagnostics.report(vm.state.value,vm.timer,vm.engine)
            vm.notice=runCatching {
                withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use {it.write(text)} }
                "Diagnóstico exportado."
            }.getOrDefault("Falha ao exportar diagnóstico.")
        }
    }
    OutlinedButton(onClick={runCatching { save.launch("TVAI-diagnostico.txt") }.onFailure {vm.notice="Sem gestor de ficheiros."}}) {
        Text("Exportar diagnóstico")
    }
}

@Composable internal fun ToolsPage(vm:Assistant) {
    val ctx=LocalContext.current
    SheetColumn {
        when(vm.page) {
            Page.TYPE -> {
                var value by remember { mutableStateOf("") }
                Section("Teclado do telemóvel")
                Hint("Selecione primeiro um campo de pesquisa na televisão. Alguns apps usam um teclado próprio. Evite palavras-passe.")
                Field(value,"Escrever ou colar"){value=it.take(180)}
                Primary("Enviar texto",vm.busy.isEmpty() && value.isNotBlank()){vm.action("input_text",value)}
                Row {
                    TextButton(onClick={vm.action("ime_delete")}){Text("Apagar carácter")}
                    TextButton(onClick={vm.action("ime_enter")}){Text("Enter")}
                }
            }
            Page.MODEL -> {
                Section("Motor nativo • ativo")
                Hint("Comandos rápidos, recomendações e pesquisa no índice local funcionam sem IA externa.")
                Section("Gemini Nano")
                Hint(vm.model.state)
                Toggle("Usar quando disponível",vm.nanoEnabled,vm::enableNano)
                if(vm.model.downloadable) Primary("Transferir modelo por AICore"){vm.downloadModel()}
                val scope=rememberCoroutineScope()
                TextButton(onClick={scope.launch {vm.model.probe()}}){Text("Verificar compatibilidade")}
                Hint("Último motor · "+vm.engine)
                MenuRow("gear","Configurar IA externa"){vm.page=Page.SETTINGS}
            }
            Page.PREFERENCES -> {
                val v=vm.viewing
                Section("Serviços subscritos")
                for((id,name) in platforms) Toggle(name,id in v.subs){vm.profile(v.copy(subs=if(it) v.subs+id else v.subs-id))}
                Section("Idiomas originais")
                for((id,name) in mapOf("pt" to "Português","en" to "Inglês","es" to "Espanhol","ja" to "Japonês","ko" to "Coreano"))
                    Toggle(name,id in v.languages){vm.profile(v.copy(languages=if(it) v.languages+id else v.languages-id))}
                Section("Duração máxima")
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    for(n in listOf(0,90,120,150,180)) FilterChip(v.minutes==n,{vm.profile(v.copy(minutes=n))},{Text(if(n==0) "Livre" else "$n min")})
                }
                Toggle("Excluir já vistos ("+v.seen.size+")",v.exclude){vm.profile(v.copy(exclude=it))}
                TextButton(onClick={vm.page=Page.SETUP}){Text("País, géneros e fontes")}
                TextButton(onClick={vm.clearMarket()}){Text("Limpar cache de pesquisas")}
                Hint("Metadados e ofertas · TMDB e JustWatch. Índice adaptado de TVmaze e Wikipédia · CC BY-SA 4.0.")
            }
            Page.SEASON -> vm.seasonItem?.let { item ->
                Section(item.title)
                Hint(if(vm.picks.synced) item.where() else "Disponibilidade por confirmar")
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    for(n in 1..item.seasons.coerceIn(1,100))
                        FilterChip(vm.seasonNumber==n,{vm.loadSeason(item,n)},{Text("T$n")})
                }
                if(vm.searching) LinearProgressIndicator()
                vm.seasonRows.forEach { EventChoice(vm,it) }
            }
            Page.MIRROR -> {
                Section("Transmitir ecrã pelo Android")
                Hint("O espelhamento depende do telemóvel e de um recetor compatível. Escolha o dispositivo e autorize no Android. Termine na notificação do sistema. Conteúdo protegido pode ficar preto.")
                Primary("Abrir opções do Android") {
                    runCatching {ctx.startActivity(Intent(Settings.ACTION_CAST_SETTINGS))}.onFailure {vm.notice="Opção indisponível neste Android."}
                }
            }
            Page.CAST -> CastPanel(vm)
            else -> Unit
        }
    }
}
@Composable private fun Toggle(label:String,on:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().clickable {change(!on)},verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f));Switch(on,change)
    }
}
@Composable private fun CastPanel(vm:Assistant) {
    val c=vm.cast
    val scope=rememberCoroutineScope()
    val gallery=rememberLauncherForActivityResult(GetContent()){uri -> if(uri!=null) scope.launch {c.prepare(uri)}}
    val camera=rememberLauncherForActivityResult(TakePicturePreview()){bitmap -> if(bitmap!=null) scope.launch {c.prepare(null,bitmap)}}
    LaunchedEffect(c){c.init()}
    Section("Recetor Cast")
    Hint(c.message)
    if(c.manager!=null) AndroidView(factory={ ctx -> MediaRouteButton(ctx).also {CastButtonFactory.setUpMediaRouteButton(ctx,it)} },modifier=Modifier.size(56.dp))
    if(c.ready) {
        val options=mapOf("cast_photo" to "Fotografia","cast_video" to "Vídeo","cast_audio" to "Áudio","camera" to "Câmara")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(6.dp)){
            for((k,name) in options) FilterChip(vm.castKind==k,{vm.castKind=k},{Text(name)})
        }
        Hint("Use uma rede privada de confiança. O ficheiro fica acessível por endereço temporário HTTP sem encriptação no Wi-Fi. Máximo 1 GB. A câmara envia uma prévia.")
        Primary("Escolher · "+options[vm.castKind]){
            runCatching {
                if(vm.castKind=="camera") camera.launch(null)
                else gallery.launch(when(vm.castKind){"cast_video"->"video/*";"cast_audio"->"audio/*";else->"image/*"})
            }.onFailure {vm.notice="Não foi possível abrir o seletor."}
        }
        if(c.label.isNotEmpty()) Primary("Transmitir · "+c.label){c.command("load")}
        Row {
            TextButton(onClick={c.command("play")}) {Text("Retomar")}
            TextButton(onClick={c.command("pause")}) {Text("Pausar")}
        }
        OutlinedButton(onClick={c.command("end")}){Text("Terminar sessão")}
    }
}
