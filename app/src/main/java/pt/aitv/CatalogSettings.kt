package pt.aitv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.util.Locale

@Composable internal fun Browse(vm: Assistant) {
    val snapshot = vm.snapshot
    val taste = vm.taste
    val picks = remember(snapshot,taste,vm.results,vm.viewing) { vm.picks }
    val titles = remember(picks) { picks.ranked("") }
    val favorites = remember(titles,taste) { titles.filter { it.preferenceId in taste.likes }.map { it.id }.toSet() }
    LibraryScreen(titles,snapshot.country,picks.snapshot?.updatedAt?:0L,picks.synced,favorites,
        seen=vm.viewing.seen,markSeen={ vm.toggleSeen(it) },
        onSetup={ vm.page = Page.SETUP },
        onPlay={ vm.submit(tr(R.string.msg_abrir_na_tv_100)+" · "+it.title,chosen=it) },
        onLike={ vm.updateTaste(taste.like(it)) },
        onHide={ vm.updateTaste(taste.hide(it)) },
        onRefresh={ vm.refreshLibrary() },
        onExplore=if(vm.direct) { more -> vm.findTitle("",more) } else null,hasResults=vm.results.isNotEmpty(),
        onQuery={vm.findTitle(it)},onSeasons={vm.loadSeason(it)},
        busy=vm.refreshing || vm.searching || vm.busy.isNotBlank(),
        onAsk={ query ->
            vm.browse(Page.PICKS,query.take(240))
        })
}

@Composable internal fun Feedback(vm: Assistant, id: String) {
    if (id.isEmpty() || id !in vm.playback.attempts) return
    val answer = vm.playback.attempts[id]
    Column(Modifier.padding(top=10.dp).fillMaxWidth().clip(cardShape).background(panel).padding(12.dp)) {
        Text(tr(R.string.msg_reproduziu_o_que_pediu_235),color=ink,fontSize=14.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            for (yes in listOf(true,false)) FilterChip(
                selected=answer==yes,
                onClick={ vm.updatePlayback(vm.playback.answer(id,yes)) },
                label={ Text(if (yes) tr(R.string.msg_sim_236) else tr(R.string.msg_nao_237)) })
        }
    }
}

@Composable internal fun CatalogSettings(vm: Assistant) {
    val saved = vm.libraryConfig
    val taste = vm.taste
    val stats = vm.playback
    val links = LocalUriHandler.current
    var country by remember(saved) { mutableStateOf(saved.country) }
    var mode by remember(saved) { mutableIntStateOf(when (saved.base.trimEnd('/')) {
        "" -> 0
        Library.TMDB_BASE -> 1
        else -> 2
    }) }
    var custom by remember(saved) { mutableStateOf(if (mode == 2) saved.base else "") }
    var token by remember(saved) { mutableStateOf(saved.token) }
    var reset by remember { mutableIntStateOf(0) }
    val candidate = LibraryConfig(country,when(mode) {
        1 -> Library.TMDB_BASE
        2 -> custom
        else -> ""
    },token)
    SheetColumn {
        Section(tr(R.string.msg_fonte_do_catalogo_238))
        Hint(tr(R.string.msg_o_tmdb_permite_pesquisar_em_varios_s_239))
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Local","TMDB",tr(R.string.msg_servidor_240)).forEachIndexed { index,name ->
                FilterChip(mode == index,{
                    if (mode != index) { mode = index; token = "" }
                },label={ Text(name) }, enabled=!vm.refreshing)
            }
        }
        if (mode != 0) {
            Field(country,tr(R.string.msg_pais_codigo_de_duas_letras_241)) { country = it.uppercase(Locale.ROOT).filter(Char::isLetter).take(2) }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("BR" to tr(R.string.msg_brasil_243),"PT" to tr(R.string.msg_portugal_245),"US" to tr(R.string.msg_eua_247)).forEach { (code,label) ->
                    FilterChip(country == code,{ country = code },label={ Text(label) })
                }
            }
            if (mode == 2) {
                Field(custom,tr(R.string.msg_servidor_https_com_v1_248)) {
                    if (custom != it.trim()) token = ""
                    custom = it.trim().take(512)
                }
                Hint(tr(R.string.msg_use_apenas_um_servidor_de_confianca_249))
            } else {
                Hint(tr(R.string.msg_use_o_token_de_leitura_da_api_do_tmd_250))
                TextButton(onClick={ runCatching { links.openUri("https://www.themoviedb.org/settings/api") } }) {
                    Text(tr(R.string.msg_obter_token_no_tmdb_251))
                }
            }
            Field(token,if (mode == 1) tr(R.string.msg_token_de_leitura_do_tmdb_252) else tr(R.string.msg_token_do_dispositivo_253),secret=true) {
                token = it.trim().removePrefix("Bearer ").take(4096)
            }
            Hint(tr(R.string.msg_a_fonte_recebe_o_pais_e_o_token_o_te_255))
        }
        if (vm.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (vm.libraryStatus.isNotEmpty()) Text(vm.libraryStatus,color=lilac)
        if (mode != 0 || saved.valid()) {
            Primary(if (mode == 0) tr(R.string.msg_desligar_e_remover_token_256) else tr(R.string.msg_guardar_e_atualizar_257),
                !vm.refreshing && (mode == 0 || candidate.valid())) {
                vm.refreshLibrary(if (mode == 0) LibraryConfig(saved.country) else candidate)
            }
        }
        HorizontalDivider(color=edge)
        Section(tr(R.string.msg_o_seu_gosto_258))
        Hint(tr(R.string.msg_os_favoritos_e_os_generos_escolhidos_259))
        val genres = listOf("Ação","Comédia","Drama","Romance","Suspense","Animação","Família","Terror","Ficção científica","Aventura","Crime","Documentário")
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            genres.forEach { genre ->
                FilterChip(genre in taste.genres,{ vm.updateTaste(taste.tag(genre)) },label={ Text(genreText(genre)) })
            }
        }
        Hint(tr(R.string.msg_favoritos_272)+taste.likes.size+tr(R.string.msg_ocultos_273)+taste.hidden.size)
        if (taste.hidden.isNotEmpty()) OutlinedButton(onClick={ vm.updateTaste(taste.copy(hidden=emptySet())) }) { Text(tr(R.string.msg_voltar_a_mostrar_ocultos_274)) }
        if (taste != Taste()) TextButton(onClick={ reset = 1 }) { Text(tr(R.string.msg_limpar_preferencias_e_favoritos_275)) }
        HorizontalDivider(color=edge)
        Section(tr(R.string.msg_reproducao_na_tv_276))
        Column(Modifier.fillMaxWidth().clip(cardShape).background(panel).padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(stats.rate?.let { "$it%" } ?: tr(R.string.msg_sem_avaliacoes_277),fontSize=24.sp,fontWeight=FontWeight.Bold,color=mint)
            if (stats.responded > 0) {
                LinearProgressIndicator(progress={ stats.successes.toFloat()/stats.responded },modifier=Modifier.fillMaxWidth(),color=mint)
                Text(tr(R.string.msg_sucessos_278)+stats.successes+" de "+stats.responded+" respostas")
            }
            Hint(tr(R.string.msg_pedidos_enviados_279)+stats.total+tr(R.string.msg_nsem_avaliacao_280)+(stats.total-stats.responded))
        }
        Hint(tr(R.string.msg_apos_um_pedido_de_reproducao_respond_281))
        if (stats.total > 0) TextButton(onClick={ reset = 2 }) { Text(tr(R.string.msg_limpar_avaliacoes_282)) }
    }
    if (reset != 0) Confirm(if (reset == 1) tr(R.string.msg_limpar_preferencias_283) else tr(R.string.msg_limpar_avaliacoes_284),
        tr(R.string.msg_esta_operacao_e_permanente_285),{ reset = 0 }) {
        if (reset == 1) vm.updateTaste(Taste()) else vm.updatePlayback(PlaybackStats())
        reset = 0
    }
}
