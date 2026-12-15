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
        onSetup={ vm.page = Page.SETUP },
        onPlay={ vm.submit("Abre «"+it.title+"» na TV",chosen=it) },
        onLike={ vm.updateTaste(taste.like(it)) },
        onHide={ vm.updateTaste(taste.hide(it)) },
        onRefresh={ vm.refreshLibrary() },
        onExplore=if(vm.direct) { more -> vm.findTitle("",more) } else null,hasResults=vm.results.isNotEmpty(),
        onQuery={vm.findTitle(it)},onSeasons={vm.loadSeason(it)},
        busy=vm.refreshing || vm.searching || vm.busy.isNotBlank(),
        onAsk={ query ->
            vm.submit("Sugere um filme ou série que combine com «"+query.take(240)+"», sem abrir.")
        })
}

@Composable internal fun Feedback(vm: Assistant, id: String) {
    if (id.isEmpty() || id !in vm.playback.attempts) return
    val answer = vm.playback.attempts[id]
    Column(Modifier.padding(top=10.dp).fillMaxWidth().clip(cardShape).background(panel).padding(12.dp)) {
        Text("Reproduziu o que pediu?",color=ink,fontSize=14.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            for (yes in listOf(true,false)) FilterChip(
                selected=answer==yes,
                onClick={ vm.updatePlayback(vm.playback.answer(id,yes)) },
                label={ Text(if (yes) "Sim" else "Não") })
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
        Section("Fonte do catálogo")
        Hint("O TMDB permite pesquisar em vários serviços por país com dados do JustWatch. A seleção diária da Netflix também aceita servidor próprio.")
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Local","TMDB","Servidor").forEachIndexed { index,name ->
                FilterChip(mode == index,{
                    if (mode != index) { mode = index; token = "" }
                },label={ Text(name) }, enabled=!vm.refreshing)
            }
        }
        if (mode != 0) {
            Field(country,"País · código de duas letras") { country = it.uppercase(Locale.ROOT).filter(Char::isLetter).take(2) }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("BR" to "Brasil","PT" to "Portugal","US" to "EUA").forEach { (code,label) ->
                    FilterChip(country == code,{ country = code },label={ Text(label) })
                }
            }
            if (mode == 2) {
                Field(custom,"Servidor HTTPS com /v1") {
                    if (custom != it.trim()) token = ""
                    custom = it.trim().take(512)
                }
                Hint("Use apenas um servidor de confiança. Introduza o token do dispositivo, sem a chave do fornecedor de IA.")
            } else {
                Hint("Use o token de leitura da API do TMDB. A consulta inclui até 20 filmes e 20 séries populares por país. Dados de disponibilidade por JustWatch.")
                TextButton(onClick={ runCatching { links.openUri("https://www.themoviedb.org/settings/api") } }) {
                    Text("Obter token no TMDB  ↗")
                }
            }
            Field(token,if (mode == 1) "Token de leitura do TMDB" else "Token do dispositivo",secret=true) {
                token = it.trim().removePrefix("Bearer ").take(4096)
            }
            Hint("A fonte recebe o país e o token. O telefone guarda o token cifrado. As capas são obtidas do TMDB. Ao mudar de fonte ou país a seleção anterior é removida.")
        }
        if (vm.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (vm.libraryStatus.isNotEmpty()) Text(vm.libraryStatus,color=lilac)
        if (mode != 0 || saved.valid()) {
            Primary(if (mode == 0) "Desligar e remover token" else "Guardar e atualizar",
                !vm.refreshing && (mode == 0 || candidate.valid())) {
                vm.refreshLibrary(if (mode == 0) LibraryConfig(saved.country) else candidate)
            }
        }
        HorizontalDivider(color=edge)
        Section("O seu gosto")
        Hint("Os favoritos e os géneros escolhidos dão prioridade a títulos semelhantes. A seleção fica no telemóvel. A IA externa recebe as opções ordenadas ao consultar o catálogo.")
        val genres = listOf("Ação","Comédia","Drama","Romance","Suspense","Animação","Família","Terror","Ficção científica","Aventura","Crime","Documentário")
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            genres.forEach { genre ->
                FilterChip(genre in taste.genres,{ vm.updateTaste(taste.tag(genre)) },label={ Text(genre) })
            }
        }
        Hint("Favoritos · "+taste.likes.size+"     Ocultos · "+taste.hidden.size)
        if (taste.hidden.isNotEmpty()) OutlinedButton(onClick={ vm.updateTaste(taste.copy(hidden=emptySet())) }) { Text("Voltar a mostrar ocultos") }
        if (taste != Taste()) TextButton(onClick={ reset = 1 }) { Text("Limpar preferências e favoritos") }
        HorizontalDivider(color=edge)
        Section("Reprodução na TV")
        Column(Modifier.fillMaxWidth().clip(cardShape).background(panel).padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(stats.rate?.let { "$it%" } ?: "Sem avaliações",fontSize=24.sp,fontWeight=FontWeight.Bold,color=mint)
            if (stats.responded > 0) {
                LinearProgressIndicator(progress={ stats.successes.toFloat()/stats.responded },modifier=Modifier.fillMaxWidth(),color=mint)
                Text("Sucessos · "+stats.successes+" de "+stats.responded+" respostas")
            }
            Hint("Pedidos enviados · "+stats.total+"\nSem avaliação · "+(stats.total-stats.responded))
        }
        Hint("Após um pedido de reprodução, responda no chat. Só as respostas «Sim» e «Não» contam para a taxa. Guardamos as últimas 200 tentativas do chat localmente. Abrir a aplicação não confirma o vídeo.")
        if (stats.total > 0) TextButton(onClick={ reset = 2 }) { Text("Limpar avaliações") }
    }
    if (reset != 0) Confirm(if (reset == 1) "Limpar preferências?" else "Limpar avaliações?",
        "Esta operação é permanente.",{ reset = 0 }) {
        if (reset == 1) vm.updateTaste(Taste()) else vm.updatePlayback(PlaybackStats())
        reset = 0
    }
}
