package com.luchor.pantalla

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.RemoteViews

/** Widget de la pantalla de inicio: muestra el valor y, al tocarlo, aplica el siguiente. */
class WidgetPantalla : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        ids.forEach { m.updateAppWidget(it, vista(ctx, m.getAppWidgetOptions(it))) }
        VigiaJob.programar(ctx)
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, opciones: Bundle) =
        m.updateAppWidget(id, vista(ctx, opciones))

    override fun onDisabled(ctx: Context) = VigiaJob.cancelar(ctx)

    companion object {
        fun ids(ctx: Context): IntArray =
            AppWidgetManager.getInstance(ctx)?.getAppWidgetIds(ComponentName(ctx, WidgetPantalla::class.java)) ?: IntArray(0)

        fun actualizar(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx) ?: return
            ids(ctx).forEach { m.updateAppWidget(it, vista(ctx, m.getAppWidgetOptions(it))) }
        }

        private fun vista(ctx: Context, opciones: Bundle?): RemoteViews {
            val ancho = opciones?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
            val angosto = ancho in 1..109          // 1 columna: solo el valor
            val v = RemoteViews(ctx.packageName, if (angosto) R.layout.widget_angosto else R.layout.widget)
            val ms = Tiempos.actual(ctx)
            val puede = Tiempos.puede(ctx)
            v.setTextViewText(R.id.valor, Tiempos.corto(ms))
            val abajo = if (puede) "Sigue: ${Tiempos.corto(Tiempos.siguiente(ctx, ms))}" else "Falta el permiso"
            if (!angosto) {
                v.setTextViewText(R.id.sigue, abajo)
                v.setViewVisibility(R.id.sigue, View.VISIBLE)
            }
            v.setContentDescription(R.id.raiz, "Tiempo de pantalla: ${Tiempos.largo(ms)}. $abajo")
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            v.setOnClickPendingIntent(
                R.id.raiz,
                if (puede) PendingIntent.getBroadcast(ctx, 2, Intent(ctx, RotarReceiver::class.java), flags)
                else PendingIntent.getActivity(ctx, 3, Intent(ctx, MainActivity::class.java), flags)
            )
            return v
        }
    }
}

/** Toque del widget. */
class RotarReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!Tiempos.rotar(ctx)) WidgetPantalla.actualizar(ctx)      // sin permiso: el widget pasa a pedirlo
    }
}

/**
 * Pone al día el widget cuando el valor se cambia por otro lado (Ajustes, otra app). Android despierta este trabajo solo
 * cuando cambia ese dato: no hay nada corriendo de fondo. Se programa únicamente si hay un widget puesto.
 */
class VigiaJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        WidgetPantalla.actualizar(this)
        programar(this)
        return false
    }

    override fun onStopJob(p: JobParameters) = false

    companion object {
        private const val ID = 7301

        fun programar(ctx: Context) {
            if (WidgetPantalla.ids(ctx).isEmpty()) return
            val uri = Settings.System.getUriFor(Settings.System.SCREEN_OFF_TIMEOUT)
            val job = JobInfo.Builder(ID, ComponentName(ctx, VigiaJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(uri, 0))
                .setTriggerContentUpdateDelay(300)
                .setTriggerContentMaxDelay(2000)
                .build()
            runCatching { ctx.getSystemService(JobScheduler::class.java).schedule(job) }
        }

        fun cancelar(ctx: Context) = ctx.getSystemService(JobScheduler::class.java).cancel(ID)
    }
}
