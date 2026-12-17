package pt.aitv

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Isolated, credential-free client. Never fetch arbitrary URLs from a catalog. */
private object PosterStore {
    private val allowed = Regex("""https://image\.tmdb\.org/t/p/w342/[a-zA-Z0-9_-]{1,128}\.(?:jpg|jpeg|webp|png)""")
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(8, TimeUnit.SECONDS).build()
    }
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private const val LIMIT = 1500L * 1024
    private val permits = Semaphore(3)

    fun cached(url: String): Bitmap? = if (url.isBlank()) null else cache.get(url)

    suspend fun load(url: String): Bitmap? {
        if (!allowed.matches(url)) return null
        return permits.withPermit {
            withContext(Dispatchers.IO) {
                cached(url) ?: try {
                    val request = Request.Builder().url(url).get().build()
                    client.newCall(request).execute().use { response ->
                        val body = response.body ?: return@use null
                        if (!response.isSuccessful || body.contentType()?.type != "image" ||
                            body.contentLength() > LIMIT || body.source().request(LIMIT + 1)) return@use null
                        val bytes = body.source().readByteArray()
                        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                        if (size.outWidth !in 1..512 || size.outHeight !in 1..1024) return@use null
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { cache.put(url, it) }
                    }
                } catch (_: java.io.IOException) { null }
            }
        }
    }
}

private val trailerUrl = Regex("""https://www\.youtube\.com/watch\?v=[a-zA-Z0-9_-]{11}""")

private fun Context.visitCatalogLink(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: Exception) {
        Toast.makeText(this, tr(R.string.msg_nao_foi_possivel_abrir_o_link_286), Toast.LENGTH_SHORT).show()
    }
}

private fun LibraryItem.kindLabel() = if (kind == "tv") tr(R.string.msg_serie_287) else tr(R.string.msg_filme_288)
private fun LibraryItem.score() = String.format(Locale.forLanguageTag(Language.tag), "%.1f", rating)
private fun LibraryItem.metadata() = buildList {
    if (year > 0) add(year.toString())
    if (minutes > 0) {
        val duration = when {
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0 -> "${minutes / 60} h"
            else -> "${minutes / 60}h${(minutes % 60).toString().padStart(2, '0')}"
        }
        add(if (kind == "tv") "$duration / ep." else duration)
    }
}.joinToString(" · ")

@Composable
internal fun LibraryScreen(
    items: List<LibraryItem>, country: String, updatedAt: Long, synced: Boolean,
    favorites: Set<String>, onSetup: () -> Unit, onPlay: (LibraryItem) -> Unit,
    onLike: (LibraryItem) -> Unit, onHide: (LibraryItem) -> Unit,
    onRefresh: () -> Unit, busy: Boolean, onAsk: (String) -> Unit, onQuery:(String)->Unit={}, onSeasons:(LibraryItem)->Unit={}, onExplore:((Boolean)->Unit)?=null, hasResults:Boolean=false,
    seen:Set<String> = emptySet(), markSeen:(LibraryItem)->Unit={}
) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var credits by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val terms = remember(items) {
        items.associate { it.id to plain(it.title + " " + it.originalTitle + " " + it.genres.joinToString(" ")) }
    }
    val results = remember(items, query, filter, favorites) {
        val words = plain(query).trim().split(Regex("""\s+"""))
        items.filter { entry ->
            val include = when (filter) {
                1 -> entry.kind == "movie"
                2 -> entry.kind == "tv"
                3 -> entry.id in favorites
                else -> true
            }
            include && words.all { it in terms[entry.id].orEmpty() }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(133.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AreaHeader(country, updatedAt, synced, busy, onSetup, onRefresh)
                QueryBox(query, { query = it }, busy) {
                    focus.clearFocus()
                    onAsk(query.trim())
                }
                if(query.isBlank() && onExplore!=null) Row {
                    TextButton(onClick={onExplore(false)},enabled=!busy){Text(tr(R.string.msg_descobrir_no_tmdb_290))}
                    if(hasResults) TextButton(onClick={onExplore(true)},enabled=!busy){Text(tr(R.string.msg_ver_mais_291))}
                }
                if(query.isNotBlank()) TextButton(onClick={focus.clearFocus();onQuery(query.trim());query=""},enabled=!busy) { Text(tr(R.string.msg_pesquisar_no_tmdb_292)) }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(tr(R.string.msg_todos_293), tr(R.string.msg_filmes_294), tr(R.string.msg_series_295), tr(R.string.msg_favoritos_296)).forEachIndexed { index, label ->
                        val active = filter == index
                        Box(Modifier.semantics { this.selected = active }
                            .clip(CircleShape).background(if (active) lilac else panel)
                            .clickable { filter = index; focus.clearFocus() }
                            .padding(horizontal = 13.dp, vertical = 10.dp)) {
                            Text(label, color = if (active) night else ink, fontSize = 13.sp,
                                lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (synced) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (results.size == 1) tr(R.string.msg_1_titulo_297) else tr(R.string.msg_results_size_titulos_298, results.size),
                            Modifier.weight(1f), color = soft, fontSize = 13.sp)
                        Text("TMDB · JustWatch", Modifier.clip(CircleShape)
                            .clickable { credits = true }.padding(6.dp), color = lilac, fontSize = 13.sp)
                    }
                }
            }
        }
        if (results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Section(if (filter == 3 && query.isBlank()) tr(R.string.msg_sem_favoritos_300) else tr(R.string.msg_nenhum_titulo_encontrado_301))
                Hint(when {
                    query.isNotBlank() -> tr(R.string.msg_experimente_outro_titulo_ou_descreva_302)
                    filter == 3 -> tr(R.string.msg_abra_um_titulo_e_toque_no_coracao_pa_303)
                    else -> tr(R.string.msg_verifique_os_filtros_ou_atualize_a_s_304)
                })
                if (query.isNotEmpty() || filter != 0)
                    OutlinedButton(onClick = { query = ""; filter = 0 }) { Text(tr(R.string.msg_limpar_filtros_305)) }
            }
        }
        items(results, key = { it.id }) { entry ->
            TitleTile(entry, entry.id in favorites) {
                focus.clearFocus()
                selected = entry.id
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            TextButton(onClick = { credits = true }) { Text(tr(R.string.msg_fontes_e_creditos_306)) }
        }
    }

    selected?.let { id ->
        items.firstOrNull { it.id == id }?.let { entry ->
            TitleDetails(entry, country, synced, entry.id in favorites, busy, entry.preferenceId in seen, {markSeen(entry)}, { selected = null },
                { selected=null;onSeasons(entry) }, { selected = null; onPlay(entry) }, { onLike(entry) }, { selected = null; onHide(entry) })
        }
    }
    if (credits) CatalogCredits { credits = false }
}

@Composable
private fun AreaHeader(country: String, updatedAt: Long, synced: Boolean, busy: Boolean,
                       onSetup: () -> Unit, onRefresh: () -> Unit) {
    val countryName = remember(country) { Locale.Builder().setRegion(country).build().getDisplayCountry(Locale.forLanguageTag(Language.tag)) }
    val date = remember(updatedAt) {
        if (updatedAt <= 0L) "" else SimpleDateFormat("dd/MM · HH:mm", Locale.forLanguageTag(Language.tag)).format(Date(updatedAt))
    }
    val stale = System.currentTimeMillis() - updatedAt > TimeUnit.DAYS.toMillis(1)
    Row(Modifier.fillMaxWidth().clip(cardShape)
        .background(Brush.linearGradient(listOf(if(Palette.light) Color(0xFFE9E6FB) else Color(0xFF2A243C), panel)))
        .clickable(onClickLabel = tr(R.string.msg_configurar_catalogo_82), onClick = onSetup)
        .padding(start = 16.dp, end = 10.dp, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (synced) tr(R.string.msg_catalogo_country_308, country) else tr(R.string.msg_selecao_local_309), fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold, color = ink)
                Spacer(Modifier.width(6.dp))
                Glyph("chevron", lilac, 16)
            }
            if (synced) {
                Text(if (stale) tr(R.string.msg_dados_antigos_date_310, date) else tr(R.string.msg_atualizado_em_date_311, date),
                    color = if (stale) danger else soft, fontSize = 13.sp, lineHeight = 18.sp)
            } else {
                Text(tr(R.string.msg_consulte_a_oferta_de_streaming_count_312, countryName),
                    color = soft, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        when {
            busy -> CircularProgressIndicator(Modifier.padding(10.dp).size(20.dp), strokeWidth = 2.dp)
            synced -> TextButton(onClick = onRefresh) { Text(tr(R.string.msg_atualizar_313), fontSize = 13.sp) }
            else -> Glyph("gear", lilac, 22)
        }
    }
}

@Composable
private fun QueryBox(query: String, update: (String) -> Unit, busy: Boolean, ask: () -> Unit) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().clip(cardShape).background(panel).border(1.dp, edge, cardShape)
        .padding(start = 14.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(18.dp)) {
            val w = size.width
            drawCircle(soft, w * .32f, Offset(w * .39f, w * .39f), style = Stroke(w * .09f))
            drawLine(soft, Offset(w * .64f, w * .64f), Offset(w * .93f, w * .93f), w * .09f, StrokeCap.Round)
        }
        BasicTextField(query, { update(it.take(160)) },
            Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 16.dp)
                .semantics { contentDescription = tr(R.string.msg_pesquisar_no_catalogo_314) },
            singleLine = true, textStyle = TextStyle(color = ink, fontSize = 15.sp),
            cursorBrush = SolidColor(lilac), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Box {
                    if (query.isEmpty()) Text(tr(R.string.msg_titulo_ou_genero_315), fontSize = 14.sp, color = soft,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            })
        TextButton(onClick = ask, enabled = !busy && query.isNotBlank(),
            colors = ButtonDefaults.textButtonColors(contentColor = lilac, disabledContentColor = soft)) {
            Glyph("chat", if (query.isBlank() || busy) soft else lilac, 16)
            Spacer(Modifier.width(6.dp))
            Text(tr(R.string.msg_pedir_a_ia_316), fontSize = 13.sp)
        }
    }
}

@Composable
private fun TitleTile(entry: LibraryItem, liked: Boolean, open: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = tr(R.string.msg_ver_detalhes_317), onClick = open)) {
        Box {
            CatalogArtwork(entry, Modifier.fillMaxWidth().aspectRatio(if (entry.poster.isBlank()) .94f else 2f/3f))
            if (liked) Box(Modifier.padding(8.dp).size(28.dp).background(Color(0xD7101016), CircleShape),
                contentAlignment = Alignment.Center) { HeartIcon(true) }
            if (entry.rating > 0) Text("★ ${entry.score()}", color = Color(0xFFFFDC89),
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.TopEnd)
                    .padding(8.dp).background(Color(0xE0101016), CircleShape).padding(8.dp, 3.dp))
        }
        Column(Modifier.padding(start = 3.dp, end = 3.dp, top = 8.dp, bottom = 2.dp)) {
            Text(entry.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(entry.kindLabel(), entry.metadata()).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 12.sp, lineHeight = 18.sp, color = soft)
        }
    }
}

@Composable
internal fun CatalogArtwork(entry: LibraryItem, modifier: Modifier) {
    // Keep requests within the bitmap budget even when an upstream snapshot
    // supplies TMDB's larger sizes for the same image.
    val poster = remember(entry.poster) {
        entry.poster.replace(Regex("""/t/p/w(?:92|154|185|500|780)/"""), "/t/p/w342/")
    }
    var image by remember(poster) { mutableStateOf(PosterStore.cached(poster)) }
    LaunchedEffect(poster) {
        if (image == null && poster.isNotBlank()) image = PosterStore.load(poster)
    }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(panel)) {
        val found = image
        if (found != null) Image(found.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else LocalArtwork(entry)
    }
}

// Abstract landscapes stand in for absent covers. They are never labelled as official art.
@Composable
private fun LocalArtwork(entry: LibraryItem) {
    val seed = entry.title.hashCode()
    val colors = when (Math.floorMod(seed, 5)) {
        0 -> listOf(Color(0xFF272344), Color(0xFF907BC7), Color(0xFFFFBAAA))
        1 -> listOf(Color(0xFF103248), Color(0xFF58ADA2), Color(0xFFFFDF9D))
        2 -> listOf(Color(0xFF371833), Color(0xFFB63D53), Color(0xFFFFAE64))
        3 -> listOf(Color(0xFF13214A), Color(0xFF2771B0), Color(0xFF9EDDDD))
        else -> listOf(Color(0xFF362454), Color(0xFFD76793), Color(0xFFFFD1A5))
    }
    Canvas(Modifier.fillMaxSize()) {
        val rng = Random(seed)
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(colors, endY = h * .82f))
        repeat(39) {
            drawCircle(Color.White.copy(alpha = rng.nextFloat() * .75f), w * (.001f + .004f * rng.nextFloat()),
                Offset(w * rng.nextFloat(), h * rng.nextFloat() * .54f))
        }
        val center = Offset(w * (.22f + rng.nextFloat() * .56f), h * (.31f + rng.nextFloat() * .2f))
        val r = w * (.115f + .153f * rng.nextFloat())
        drawCircle(Brush.radialGradient(listOf(colors.last().copy(.7f), Color.Transparent), center, r * 2.2f),
            r * 2.2f, center)
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFF3D0), colors.last()), center.y - r, center.y + r), r, center)
        if (seed % 2 == 0) drawCircle(Color.White.copy(.45f), r * 1.15f, center, style = Stroke(.003f * w))
        repeat(4) { row ->
            val base = h * (.62f + row * .12f)
            val color = lerp(colors.first(), night, row * .23f).copy(alpha = .46f + .18f * row)
            if (seed % 3 == 0) {
                repeat(16) {
                    val y = base - rng.nextFloat() * .22f * h
                    drawRect(color, Offset(it * w / 16, y), Size(w / 16 + 1, h - y))
                    if (rng.nextBoolean()) drawRect(colors.last().copy(.8f), Offset((it + .4f) * w / 16, y + .02f * h),
                        Size(w * .019f, h * .012f))
                }
            } else {
                val path = Path().apply {
                    moveTo(0f, h)
                    for (n in 0..18) {
                        lineTo(n * w / 18, base - .17f * h * (if (n == 0 || n == 18) 1f else rng.nextFloat()))
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(path, color)
            }
        }
    }
}

@Composable
private fun HeartIcon(filled: Boolean) {
    val path = remember {
        PathParser().parsePathString("M12 21L3.5 12C-2 5 7-1 12 6C17-1 26 5 20.5 12Z").toPath()
    }
    Canvas(Modifier.size(18.dp).semantics { if (filled) contentDescription = tr(R.string.msg_favorito_318) }) {
        scale(size.width / 24, size.height / 24, Offset.Zero) {
            drawPath(path, lilac, style = if (filled) androidx.compose.ui.graphics.drawscope.Fill else Stroke(2f))
        }
    }
}

@Composable
private fun TitleDetails(entry: LibraryItem, country: String, synced: Boolean, liked: Boolean, busy: Boolean, seen:Boolean, markSeen:()->Unit,
                         dismiss: () -> Unit, seasons:()->Unit, play: () -> Unit, like: () -> Unit, hide: () -> Unit) {
    val context = LocalContext.current
    var hiding by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.padding(14.dp).widthIn(max = 480.dp), shape = RoundedCornerShape(24.dp),
            color = panel, contentColor = ink) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (synced) "${entry.provider} · $country" else tr(R.string.msg_selecao_local_309), color = mint,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = dismiss) { Text(tr(R.string.msg_fechar_319)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CatalogArtwork(entry, Modifier.fillMaxWidth(.32f).aspectRatio(2f/3f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(entry.title, style = heroFont, fontSize = 22.sp, lineHeight = 26.sp)
                        Hint(listOf(entry.kindLabel(), entry.metadata()).filter { it.isNotBlank() }.joinToString(" · "))
                        if (entry.rating > 0) Text("★ ${entry.score()} / 10 · TMDB", color = if(Palette.light) Color(0xFF905100) else Color(0xFFFFDC89),
                            fontSize = 13.sp)
                    }
                }
                if (entry.genres.isNotEmpty())
                    Text(entry.genres.take(4).joinToString(" · ",transform=::genreText), color = lilac, fontSize = 14.sp, lineHeight = 19.sp)
                if (entry.overview.isNotBlank()) Text(entry.overview, fontSize = 15.sp, lineHeight = 22.sp)
                if (entry.seasons>0) OutlinedButton(onClick=seasons) { Text(tr(R.string.msg_temporadas_e_episodios_321)) }
                if(synced) Hint(entry.where())
                if (!synced) Hint(tr(R.string.msg_a_disponibilidade_nesta_regiao_count_322, country))
                if (trailerUrl.matches(entry.trailer)) {
                    OutlinedButton(onClick = { context.visitCatalogLink(entry.trailer) }, modifier = Modifier.fillMaxWidth()) {
                        Glyph("play", lilac, 16)
                        Spacer(Modifier.width(8.dp))
                        Text(tr(R.string.msg_ver_trailer_no_youtube_323))
                    }
                }
                TextButton(onClick=markSeen) { Text(if(seen) tr(R.string.msg_marcar_como_nao_visto_683) else tr(R.string.msg_marcar_como_visto_682)) }
                Primary(if (entry.netflixId.isBlank()) tr(R.string.msg_ver_na_tv_324) else tr(R.string.msg_abrir_na_tv_100), !busy, play)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = like, modifier = Modifier.weight(1f)) {
                        HeartIcon(liked)
                        Spacer(Modifier.width(6.dp))
                        Text(if (liked) tr(R.string.msg_remover_dos_favoritos_325) else tr(R.string.msg_adicionar_aos_favoritos_326), fontSize = 13.sp)
                    }
                    TextButton(onClick = { hiding = true }) { Text(tr(R.string.msg_ocultar_327), color = soft) }
                }
            }
        }
    }
    if (hiding) Confirm(tr(R.string.msg_ocultar_este_titulo_328), tr(R.string.msg_entry_title_deixara_de_aparecer_nas_329, entry.title),
        { hiding = false }, hide)
}

@Composable
private fun CatalogCredits(dismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(R.string.msg_fontes_e_creditos_306)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { context.visitCatalogLink("https://www.themoviedb.org/") }) {
                    TmdbLogo()
                    Spacer(Modifier.width(8.dp))
                    Glyph("diagonal", lilac, 16)
                }
                Hint("This product uses the TMDB API but is not endorsed or certified by TMDB.")
                TextButton(onClick = { context.visitCatalogLink("https://www.justwatch.com/") }) {
                    Text(tr(R.string.msg_disponibilidade_por_justwatch_331))
                    Glyph("diagonal", lilac, 16)
                }
                Hint(tr(R.string.msg_as_ofertas_podem_variar_por_pais_e_p_332))
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(tr(R.string.msg_fechar_319)) } }
    )
}

// Official blue_short logo, https://www.themoviedb.org/about/logos-attribution
@Composable
private fun TmdbLogo() {
    val path = remember {
        PathParser().parsePathString("M191.85,35.37h63.9A17.67,17.67,0,0,0,273.42,17.7h0A17.67,17.67,0,0,0,255.75,0h-63.9A17.67,17.67,0,0,0,174.18,17.7h0A17.67,17.67,0,0,0,191.85,35.37ZM10.1,35.42h7.8V6.92H28V0H0v6.9H10.1Zm28.1,0H46V8.25h.1L55.05,35.4h6L70.3,8.25h.1V35.4h7.8V0H66.45l-8.2,23.1h-.1L50,0H38.2ZM89.14.12h11.7a33.56,33.56,0,0,1,8.08,1,18.52,18.52,0,0,1,6.67,3.08,15.09,15.09,0,0,1,4.53,5.52,18.5,18.5,0,0,1,1.67,8.25,16.91,16.91,0,0,1-1.62,7.58,16.3,16.3,0,0,1-4.38,5.5,19.24,19.24,0,0,1-6.35,3.37,24.53,24.53,0,0,1-7.55,1.15H89.14Zm7.8,28.2h4a21.66,21.66,0,0,0,5-.55A10.58,10.58,0,0,0,110,26a8.73,8.73,0,0,0,2.68-3.35,11.9,11.9,0,0,0,1-5.08,9.87,9.87,0,0,0-1-4.52,9.17,9.17,0,0,0-2.63-3.18A11.61,11.61,0,0,0,106.22,8a17.06,17.06,0,0,0-4.68-.63h-4.6ZM133.09.12h13.2a32.87,32.87,0,0,1,4.63.33,12.66,12.66,0,0,1,4.17,1.3,7.94,7.94,0,0,1,3,2.72,8.34,8.34,0,0,1,1.15,4.65,7.48,7.48,0,0,1-1.67,5,9.13,9.13,0,0,1-4.43,2.82V17a10.28,10.28,0,0,1,3.18,1,8.51,8.51,0,0,1,2.45,1.85,7.79,7.79,0,0,1,1.57,2.62,9.16,9.16,0,0,1,.55,3.2,8.52,8.52,0,0,1-1.2,4.68,9.32,9.32,0,0,1-3.1,3A13.38,13.38,0,0,1,152.32,35a22.5,22.5,0,0,1-4.73.5h-14.5Zm7.8,14.15h5.65a7.65,7.65,0,0,0,1.78-.2,4.78,4.78,0,0,0,1.57-.65,3.43,3.43,0,0,0,1.13-1.2,3.63,3.63,0,0,0,.42-1.8A3.3,3.3,0,0,0,151,8.6a3.42,3.42,0,0,0-1.23-1.13A6.07,6.07,0,0,0,148,6.9a9.9,9.9,0,0,0-1.85-.18h-5.3Zm0,14.65h7a8.27,8.27,0,0,0,1.83-.2,4.67,4.67,0,0,0,1.67-.7,3.93,3.93,0,0,0,1.23-1.3,3.8,3.8,0,0,0,.47-1.95,3.16,3.16,0,0,0-.62-2,4,4,0,0,0-1.58-1.18,8.23,8.23,0,0,0-2-.55,15.12,15.12,0,0,0-2.05-.15h-5.9Z").toPath()
    }
    Canvas(Modifier.width(104.dp).aspectRatio(273.42f / 35.52f).semantics { contentDescription = "TMDB" }) {
        scale(size.width / 273.42f, size.height / 35.52f, Offset.Zero) {
            drawPath(path, Brush.horizontalGradient(0f to Color(0xFF90CEA1), .56f to Color(0xFF3CBEC9),
                1f to Color(0xFF00B3E5), endX = 273.42f))
        }
    }
}
