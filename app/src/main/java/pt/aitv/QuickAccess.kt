package pt.aitv

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import android.widget.RemoteViews

// Public launch targets can navigate only. Never accept a command or a device from an Intent.
internal object QuickAccess {
    private val targets=mapOf(R.id.quickRemote to Page.REMOTE,R.id.quickTimer to Page.TIMER,R.id.quickKeyboard to Page.TYPE)
    fun page(action:String?)=targets.values.firstOrNull { action=="pt.aitv.assistant.open."+it.name }
    fun intent(context:Context,p:Page)=Intent(context,MainActivity::class.java)
        .setAction("pt.aitv.assistant.open."+p.name)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    fun launch(context:Context,p:Page)=PendingIntent.getActivity(context,p.ordinal,intent(context,p),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun views(context:Context)=RemoteViews(context.packageName,R.layout.quick).apply {
        targets.forEach { (id,page)->
            setOnClickPendingIntent(id,launch(context,page))
            setTextViewText(id,if(page==Page.TYPE) tr(R.string.msg_teclado_660) else page.label)
        }
    }
}

class QuickWidget:AppWidgetProvider() {
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray) {
        manager.updateAppWidget(ids,QuickAccess.views(context))
    }
}

class RemoteTile:TileService() {
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        if(Build.VERSION.SDK_INT>=34) startActivityAndCollapse(QuickAccess.launch(this,Page.REMOTE))
        else startActivityAndCollapse(QuickAccess.intent(this,Page.REMOTE))
    }
}
