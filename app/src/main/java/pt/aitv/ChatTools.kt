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

@Composable internal fun MenuRow(icon:String,label:String,action:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(cardShape).clickable(onClick=action).padding(12.dp,13.dp),
        horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
        Glyph(icon,ink,20)
        Text(label, maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
@Composable internal fun SideMenu(vm:Assistant,close:()->Unit) {
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Field(q,tr(R.string.msg_pesquisar_conversas_177)){q=it}
        Spacer(Modifier.height(12.dp))
        if(q.isBlank()) {
            MenuRow("edit",tr(R.string.msg_nova_conversa_80)){vm.openChat();close()}
            for(p in listOf(Page.TOOLS,Page.LIBRARY,Page.DEVICES,Page.ROUTINES,Page.MODEL,Page.PREFERENCES,Page.PREMIUM,Page.SETTINGS))
                MenuRow(p.icon,p.label){vm.page=p;close()}
            HorizontalDivider(color=edge,modifier=Modifier.padding(vertical=12.dp))
        }
        MenuRow("history",tr(R.string.msg_historico_13)){vm.page=Page.HISTORY;close()}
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
            for((name,kind) in listOf(tr(R.string.msg_camara_178) to "camera",tr(R.string.msg_fotografias_179) to "cast_photo",tr(R.string.msg_videos_180) to "cast_video",tr(R.string.msg_audio_181) to "cast_audio"))
                MenuRow(if(kind=="cast_video") "play" else "library",name) { vm.castKind=kind;close();vm.page=Page.CAST }
            HorizontalDivider(color=edge)
            for(p in listOf(Page.TYPE,Page.CAST,Page.MIRROR,Page.REMOTE,Page.TIMER,Page.POWER,Page.LIBRARY,Page.ROUTINES,Page.TOOLS))
                MenuRow(p.icon,p.label){close();vm.page=p}
        }
    }
}

@Composable internal fun PickCard(vm:Assistant,item:LibraryItem) {
    Row(Modifier.padding(top=14.dp).fillMaxWidth().clip(cardShape).background(panel).padding(12.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        CatalogArtwork(item,Modifier.width(88.dp).height(132.dp).clip(cardShape))
        Column(Modifier.weight(1f)) {
            Text(item.title,fontWeight=FontWeight.Bold,fontSize=18.sp)
            Hint(listOfNotNull(item.year.takeIf{it>0}?.toString(),item.genres.firstOrNull()?.let(::genreText),
                item.minutes.takeIf{it>0}?.let{"$it min"},item.rating.takeIf{it>0}?.let{"★ $it"}).joinToString(" · "))
            Hint(if(vm.picks.synced) item.where() else tr(R.string.msg_disponibilidade_por_confirmar_182))
            TextButton(onClick={ vm.toggleSeen(item) }) { Text(if(item.preferenceId in vm.viewing.seen) tr(R.string.msg_marcar_como_nao_visto_683) else tr(R.string.msg_marcar_como_visto_682)) }
            Button(onClick={vm.submit(tr(R.string.msg_abrir_na_tv_100)+" · "+item.title,chosen=item)}) { Text(tr(R.string.msg_abrir_na_tv_100)) }
        }
    }
}
@Composable internal fun EventChoice(vm:Assistant,e:Event) {
    Column(Modifier.padding(top=10.dp).fillMaxWidth().clip(cardShape).background(panel)
        .clickable {vm.pickEpisode(e)}.padding(14.dp)) {
        Text(e.label,fontWeight=FontWeight.Medium)
        if(e.source=="TMDB") Text(e.description,maxLines=4,overflow=TextOverflow.Ellipsis,color=soft)
        Text(if(e.verified()!=null) tr(R.string.msg_abrir_na_netflix_184) else tr(R.string.msg_pesquisar_serie_na_tv_185),color=lilac,fontSize=14.sp)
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
                tr(R.string.msg_diagnostico_exportado_186)
            }.getOrDefault(tr(R.string.msg_falha_ao_exportar_diagnostico_187))
        }
    }
    OutlinedButton(onClick={runCatching { save.launch("TVAI-diagnostico.txt") }.onFailure {vm.notice=tr(R.string.msg_sem_gestor_de_ficheiros_189)}}) {
        Text(tr(R.string.msg_exportar_diagnostico_190))
    }
}

@Composable internal fun ToolsPage(vm:Assistant) {
    val ctx=LocalContext.current
    SheetColumn {
        when(vm.page) {
            Page.TYPE -> {
                val live by vm.state.collectAsState()
                if(!live.ime){ConnectionHint(vm,live);return@SheetColumn}
                var value by remember { mutableStateOf("") }
                Section(tr(R.string.msg_teclado_do_telemovel_191))
                Hint(tr(R.string.msg_selecione_primeiro_um_campo_de_pesqu_192))
                Field(value,tr(R.string.msg_escrever_ou_colar_193)){value=it.take(180)}
                Primary(tr(R.string.msg_enviar_texto_194),vm.busy.isEmpty() && value.isNotBlank()){vm.action("input_text",value)}
                if(live.keys) Row {
                    TextButton(onClick={vm.action("ime_delete")}){Text(tr(R.string.msg_apagar_caracter_195))}
                    TextButton(onClick={vm.action("ime_enter")}){Text(tr(R.string.msg_enter_196))}
                }
            }
            Page.MODEL -> {
                val q=vm.qwen
                Section(tr(R.string.ai_title))
                Hint(tr(R.string.ai_body))
                Primary(tr(R.string.q_sample),vm.busy.isEmpty()){vm.submit(tr(R.string.q_example))}
                HorizontalDivider(color=edge)
                Section("Qwen3 · 0.6B INT4")
                if(!q.compatible) Hint(tr(R.string.q_unsupported))
                else {
                    if(q.installed) {
                        Toggle(tr(R.string.q_use),q.enabled){if(!q.running)q.enable(it)}
                        if(q.selected) {
                            Hint(tr(R.string.q_localonly))
                            var question by remember { mutableStateOf("") }
                            Field(question,tr(R.string.q_chat)){question=it.take(470)}
                            Primary(tr(R.string.q_chat),!q.running && vm.busy.isEmpty()){
                                val input=question.trim().ifEmpty{tr(R.string.q_question)}
                                vm.submit("/qwen "+input,display=input)
                            }
                            Hint(tr(R.string.q_question))
                        }
                        TextButton(onClick=vm::deleteQwen,enabled=!q.running){Text(tr(R.string.q_remove),color=danger)}
                    } else {
                        Hint(tr(R.string.q_body))
                        if(q.progress>=0) {
                            LinearProgressIndicator(progress={q.progress/100f},modifier=Modifier.fillMaxWidth())
                            TextButton(onClick=q::stop){Text(tr(R.string.msg_cancelar_85)+" · "+q.progress+"%")}
                        } else Primary(tr(R.string.q_download)){vm.installQwen()}
                    }
                    if(q.error!=0) Hint(tr(q.error))
                }
                HorizontalDivider(color=edge)
                Section(tr(R.string.msg_motor_nativo_ativo_197))
                Hint(tr(R.string.msg_comandos_rapidos_recomendacoes_e_pes_198))
                Section("Gemini Nano")
                Hint(vm.model.state)
                Toggle(tr(R.string.msg_usar_quando_disponivel_199),vm.nanoEnabled,vm::enableNano)
                if(vm.model.downloadable) Primary(tr(R.string.msg_transferir_modelo_por_aicore_200)){vm.downloadModel()}
                val scope=rememberCoroutineScope()
                TextButton(onClick={scope.launch {vm.model.probe()}}){Text(tr(R.string.msg_verificar_compatibilidade_201))}
                Hint(tr(R.string.msg_ultimo_motor_202)+vm.engine)
                MenuRow("gear",tr(R.string.msg_configurar_ia_externa_203)){vm.page=Page.SETTINGS}
            }
            Page.PREFERENCES -> {
                val v=vm.viewing
                Section(tr(R.string.msg_servicos_subscritos_204))
                for((id,name) in platforms) Toggle(name,id in v.subs){vm.profile(v.copy(subs=if(it) v.subs+id else v.subs-id))}
                Section(tr(R.string.msg_idiomas_originais_205))
                for((id,name) in mapOf("pt" to tr(R.string.msg_portugues_206),"en" to tr(R.string.msg_ingles_207),"es" to tr(R.string.msg_espanhol_208),"ja" to tr(R.string.msg_japones_209),"ko" to tr(R.string.msg_coreano_210)))
                    Toggle(name,id in v.languages){vm.profile(v.copy(languages=if(it) v.languages+id else v.languages-id))}
                Section(tr(R.string.msg_duracao_maxima_211))
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    for(n in listOf(0,90,120,150,180)) FilterChip(v.minutes==n,{vm.profile(v.copy(minutes=n))},{Text(if(n==0) tr(R.string.msg_livre_212) else "$n min")})
                }
                Toggle(tr(R.string.msg_excluir_ja_vistos_213)+v.seen.size+")",v.exclude){vm.profile(v.copy(exclude=it))}
                TextButton(onClick={vm.page=Page.SETUP}){Text(tr(R.string.msg_pais_generos_e_fontes_214))}
                TextButton(onClick={vm.clearMarket()}){Text(tr(R.string.msg_limpar_cache_de_pesquisas_215))}
                Hint(tr(R.string.msg_metadados_e_ofertas_tmdb_e_justwatch_216))
            }
            Page.SEASON -> vm.seasonItem?.let { item ->
                Section(item.title)
                Hint(if(vm.picks.synced) item.where() else tr(R.string.msg_disponibilidade_por_confirmar_182))
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    for(n in 1..item.seasons.coerceIn(1,100))
                        FilterChip(vm.seasonNumber==n,{vm.loadSeason(item,n)},{Text("T$n")})
                }
                if(vm.searching) LinearProgressIndicator()
                vm.seasonRows.forEach { EventChoice(vm,it) }
            }
            Page.MIRROR -> {
                Section(tr(R.string.msg_transmitir_ecra_pelo_android_217))
                Hint(tr(R.string.msg_o_espelhamento_depende_do_telemovel_218))
                Primary(tr(R.string.msg_abrir_opcoes_do_android_219)) {
                    runCatching {ctx.startActivity(Intent(Settings.ACTION_CAST_SETTINGS))}.onFailure {vm.notice=tr(R.string.msg_opcao_indisponivel_neste_android_220)}
                }
            }
            Page.CAST -> CastPanel(vm)
            else -> Unit
        }
    }
}
@Composable internal fun Toggle(label:String,on:Boolean,change:(Boolean)->Unit) {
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
    Section(tr(R.string.msg_recetor_cast_221))
    Hint(c.message)
    if(c.manager!=null) AndroidView(factory={ ctx -> MediaRouteButton(ctx).also {CastButtonFactory.setUpMediaRouteButton(ctx,it)} },modifier=Modifier.size(56.dp))
    if(c.ready) {
        val options=mapOf("cast_photo" to tr(R.string.msg_fotografia_222),"cast_video" to tr(R.string.msg_video_223),"cast_audio" to tr(R.string.msg_audio_181),"camera" to tr(R.string.msg_camara_178))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(6.dp)){
            for((k,name) in options) FilterChip(vm.castKind==k,{vm.castKind=k},{Text(name)})
        }
        Hint(tr(R.string.msg_use_uma_rede_privada_de_confianca_o_224))
        Primary(tr(R.string.msg_escolher_225)+options[vm.castKind]){
            runCatching {
                if(vm.castKind=="camera") camera.launch(null)
                else gallery.launch(when(vm.castKind){"cast_video"->"video/*";"cast_audio"->"audio/*";else->"image/*"})
            }.onFailure {vm.notice=tr(R.string.msg_nao_foi_possivel_abrir_o_seletor_226)}
        }
        if(c.label.isNotEmpty()) Primary(tr(R.string.msg_transmitir_227)+c.label){c.command("load")}
        Row {
            TextButton(onClick={c.command("play")}) {Text(tr(R.string.msg_retomar_228))}
            TextButton(onClick={c.command("pause")}) {Text(tr(R.string.msg_pausar_229))}
        }
        OutlinedButton(onClick={c.command("end")}){Text(tr(R.string.msg_terminar_sessao_230))}
    }
}
