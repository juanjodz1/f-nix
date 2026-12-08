package com.fenixasistente.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.fenixasistente.app.MainActivity
import com.fenixasistente.app.R

/** Widget 1×1 con la llama de Fénix: al tocarlo abre la app y empieza a escuchar en el acto. */
class WidgetFenix : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val abrir = PendingIntent.getActivity(
            context, 0, MainActivity.intentHablar(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val vista = RemoteViews(context.packageName, R.layout.widget_fenix).apply {
            setOnClickPendingIntent(R.id.widget_raiz, abrir)
        }
        manager.updateAppWidget(ids, vista)
    }
}
