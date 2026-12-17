package pt.aitv

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.*
import java.util.Locale

internal object Language {
    val choices = listOf("en","es","pt-PT","pt-BR","fr","de","ru")
    private var context by mutableStateOf<Context?>(null)
    var tag by mutableStateOf("pt-PT")
        private set
    var manual by mutableStateOf("")
        private set
    var voice by mutableStateOf("")
        private set
    var theme by mutableIntStateOf(0)
        private set
    internal var fixture: ((Int)->String)?=null
    fun resolve(locale:Locale):String = when(locale.language) {
        "pt" -> if(locale.country=="BR") "pt-BR" else "pt-PT"
        in choices -> locale.language
        else -> "en"
    }
    fun refresh(ctx:Context) {
        val app = ctx.applicationContext
        val prefs=app.getSharedPreferences("appearance",Context.MODE_PRIVATE)
        val system=if(Build.VERSION.SDK_INT>=33) app.getSystemService(LocaleManager::class.java)?.systemLocales?.let { if(it.isEmpty) null else it[0] } else null
        manual=if(Build.VERSION.SDK_INT>=33) app.getSystemService(LocaleManager::class.java)?.applicationLocales?.toLanguageTags()?.substringBefore(',').orEmpty()
            else prefs.getString("language","").orEmpty()
        voice=prefs.getString("voice","").orEmpty()
        theme=prefs.getInt("theme",0)
        set(app,manual.takeIf {it in choices} ?: resolve(system ?: ctx.resources.configuration.locales[0]))
    }
    fun set(ctx:Context,language:String) {
        val config=Configuration(ctx.resources.configuration)
        config.setLocale(Locale.forLanguageTag(language))
        context=ctx.applicationContext.createConfigurationContext(config)
        tag=language
        runCatching {
            val widgets=android.appwidget.AppWidgetManager.getInstance(ctx)
            val widget=android.content.ComponentName(ctx,QuickWidget::class.java)
            if(widgets.getAppWidgetIds(widget).isNotEmpty()) widgets.updateAppWidget(widget,QuickAccess.views(ctx))
        }
    }
    fun change(ctx:Context,value:String) {
        require(value.isEmpty() || value in choices)
        if(Build.VERSION.SDK_INT>=33) ctx.getSystemService(LocaleManager::class.java).applicationLocales=LocaleList.forLanguageTags(value)
        else ctx.getSharedPreferences("appearance",0).edit().putString("language",value).apply()
        refresh(ctx)
    }
    fun setVoiceLanguage(ctx:Context,value:String) {
        ctx.getSharedPreferences("appearance",0).edit().putString("voice",value).apply()
        voice=value
    }
    fun appearance(ctx:Context,index:Int) {
        ctx.getSharedPreferences("appearance",0).edit().putInt("theme",index).apply()
        theme=index
    }
    fun text(@StringRes id:Int):String = context?.getString(id) ?: requireNotNull(fixture)(id)
}
internal fun tr(@StringRes id:Int,vararg fields:Any?):String {
    val pattern=Language.text(id)
    return if(fields.isEmpty()) pattern else String.format(Locale.forLanguageTag(Language.tag),pattern,*fields)
}
internal fun genreText(key:String):String {
    val ids=mapOf("Ação" to R.string.msg_acao_260,"Comédia" to R.string.msg_comedia_261,"Drama" to R.string.msg_drama_262,"Romance" to R.string.msg_romance_263,
        "Suspense" to R.string.msg_suspense_264,"Animação" to R.string.msg_animacao_265,"Família" to R.string.msg_familia_266,"Terror" to R.string.msg_terror_267,
        "Ficção científica" to R.string.msg_ficcao_cientifica_268,"Aventura" to R.string.msg_aventura_269,"Crime" to R.string.msg_crime_270,"Documentário" to R.string.msg_documentario_271,
        "Música" to R.string.msg_musica_713,"Mistério" to R.string.msg_misterio_714,"Fantasia" to R.string.msg_fantasia_715,"História" to R.string.msg_historia_716,"Guerra" to R.string.msg_guerra_717,"Faroeste" to R.string.msg_ocidental_718,"Telefilme" to R.string.msg_telefilme_720)
    return ids[key]?.let { tr(it) } ?: key
}
