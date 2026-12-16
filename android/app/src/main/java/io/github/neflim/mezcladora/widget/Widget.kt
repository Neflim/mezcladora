package io.github.neflim.mezcladora.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.github.neflim.mezcladora.MainActivity
import io.github.neflim.mezcladora.R
import io.github.neflim.mezcladora.nucleo.Atajos
import io.github.neflim.mezcladora.red.hacerAtajo
import java.util.concurrent.Executors

// El widget de la pantalla de inicio: bajar, subir y silenciar el volumen general de la PC, y
// apagar el micrófono, sin abrir la app. Cada botón abre una conexión cortita con la PC.

private const val ACCION = "io.github.neflim.mezcladora.ATAJO"
private const val EXTRA_ACCION = "accion"

private fun boton(context: Context, accion: String, codigo: Int): PendingIntent {
    val intent = Intent(context, WidgetMezcladora::class.java).setAction(ACCION).putExtra(EXTRA_ACCION, accion)
    return PendingIntent.getBroadcast(
        context,
        codigo,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

private fun vista(context: Context, texto: String?): RemoteViews {
    val vista = RemoteViews(context.packageName, R.layout.widget_mezcladora)
    val preferencias = context.getSharedPreferences("mezcladora", Context.MODE_PRIVATE)
    vista.setTextViewText(R.id.titulo, preferencias.getString("pc_nombre", null) ?: "Mezcladora")
    vista.setTextViewText(R.id.estado, texto ?: "Volumen de la PC")
    val abrir = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    vista.setOnClickPendingIntent(R.id.textos, abrir)
    vista.setOnClickPendingIntent(R.id.menos, boton(context, Atajos.MENOS, 1))
    vista.setOnClickPendingIntent(R.id.mas, boton(context, Atajos.MAS, 2))
    vista.setOnClickPendingIntent(R.id.silencio, boton(context, Atajos.SILENCIO, 3))
    vista.setOnClickPendingIntent(R.id.microfono, boton(context, Atajos.MICROFONO, 4))
    vista.setOnClickPendingIntent(R.id.medios, boton(context, Atajos.MEDIOS, 5))
    return vista
}

private fun mostrar(context: Context, texto: String?) {
    val manager = AppWidgetManager.getInstance(context)
    val ids = manager.getAppWidgetIds(ComponentName(context, WidgetMezcladora::class.java))
    if (ids.isNotEmpty()) manager.updateAppWidget(ids, vista(context, texto))
}

class WidgetMezcladora : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetManager.updateAppWidget(appWidgetIds, vista(context, null))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACCION) return
        val accion = intent.getStringExtra(EXTRA_ACCION) ?: return
        val aplicacion = context.applicationContext
        mostrar(aplicacion, "…")
        // Los toques seguidos van en fila: así tres toques de «+» suben tres pasos y no uno solo.
        val pendiente = goAsync()
        cola.execute {
            try {
                mostrar(aplicacion, hacerAtajo(aplicacion, accion))
            } finally {
                pendiente.finish()
            }
        }
    }

    companion object {
        private val cola = Executors.newSingleThreadExecutor { tarea ->
            Thread(tarea, "mezcladora-widget").apply { isDaemon = true }
        }

        fun actualizar(context: Context) {
            mostrar(context.applicationContext, null)
        }

        fun ejecutar(tarea: () -> Unit) {
            cola.execute(tarea)
        }
    }
}
