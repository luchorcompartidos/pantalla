package com.luchor.pantalla

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.util.Log

/**
 * «Volver al más corto al apagar la pantalla» (opcional, apagado por defecto).
 * Android avisa que la pantalla se apagó solo a un proceso vivo, así que mientras hay un valor largo puesto desde la app
 * corre [VueltaService] (con su notificación); con el valor más corto no corre nada.
 * `pendiente` = valor largo puesto desde la app (0 = nada que deshacer). Si después se cambió a mano en Ajustes, se respeta.
 */
object Vuelta {
    fun activa(ctx: Context) = Tiempos.prefs(ctx).getBoolean("volver", false)

    fun pendiente(ctx: Context) = Tiempos.prefs(ctx).getInt("pendiente", 0)

    private fun anotar(ctx: Context, ms: Int) = Tiempos.prefs(ctx).edit().putInt("pendiente", ms).apply()

    fun configurar(ctx: Context, si: Boolean) {
        Tiempos.prefs(ctx).edit().putBoolean("volver", si).apply()
        despuesDeAplicar(ctx, Tiempos.actual(ctx))
    }

    fun despuesDeAplicar(ctx: Context, ms: Int) {
        if (activa(ctx) && ms > Tiempos.base(ctx)) {
            anotar(ctx, ms)
            // Con el servicio ya en marcha solo se cambia el texto: así nunca queda un arranque a medio entregar.
            VueltaService.viva?.refrescar() ?: arrancar(ctx)
        } else {
            anotar(ctx, 0)
            // Nunca stopService(): si el servicio todavía no llegó a mostrarse, Android cierra la app.
            VueltaService.viva?.terminar()
        }
    }

    /** Si Android cerró el servicio, lo vuelve a levantar (al abrir la app o el panel). */
    fun asegurar(ctx: Context) {
        if (activa(ctx) && pendiente(ctx) != 0 && VueltaService.viva == null) arrancar(ctx)
    }

    private fun arrancar(ctx: Context) {
        runCatching { ctx.startForegroundService(Intent(ctx, VueltaService::class.java)) }
            .onFailure { Log.w("Pantalla", "No se pudo iniciar la vuelta automática", it) }
    }

    /** La pantalla se apagó (o el teléfono se reinició): vuelve al más corto, salvo que se haya cambiado a mano. */
    fun volver(ctx: Context) {
        val p = pendiente(ctx)
        val cambiado = p == 0 || Tiempos.actual(ctx) != p
        if (cambiado || !Tiempos.aplicar(ctx, Tiempos.base(ctx))) despuesDeAplicar(ctx, 0)
    }
}

class VueltaService : Service() {
    private val apagado = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) = Vuelta.volver(this@VueltaService)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(apagado, IntentFilter(Intent.ACTION_SCREEN_OFF))      // solo la envía el sistema
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(ID, aviso())
        } catch (e: Exception) {           // Android 12+: reinicio en segundo plano no permitido
            Log.w("Pantalla", "Sin primer plano", e)
            stopSelf()
            return START_NOT_STICKY
        }
        viva = this
        if (intent?.action == VOLVER) Vuelta.volver(this)
        if (Vuelta.pendiente(this) == 0) { terminar(); return START_NOT_STICKY }
        return START_STICKY
    }

    fun refrescar() = getSystemService(NotificationManager::class.java).notify(ID, aviso())

    fun terminar() {
        viva = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (viva === this) viva = null
        unregisterReceiver(apagado)
        super.onDestroy()
    }

    private fun aviso(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANAL, "Vuelta automática", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Se ve mientras hay un tiempo largo que va a volver solo al apagar la pantalla"
                setShowBadge(false)
            }
        )
        val f = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val base = Tiempos.corto(Tiempos.base(this))
        val volver = PendingIntent.getService(this, 4, Intent(this, VueltaService::class.java).setAction(VOLVER), f)
        return Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_pantalla)
            .setContentTitle("Pantalla en ${Tiempos.corto(Tiempos.actual(this))}")
            .setContentText("Vuelve a $base al apagar la pantalla")
            .setContentIntent(PendingIntent.getActivity(this, 5, Intent(this, MainActivity::class.java), f))
            .addAction(Notification.Action.Builder(null, "Volver ahora", volver).build())
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        /** Servicio en marcha y ya mostrado (mismo proceso y mismo hilo que el botón y el widget). */
        var viva: VueltaService? = null
            private set
        private const val CANAL = "vuelta_v1"
        private const val ID = 7302
        private const val VOLVER = "volver"
    }
}

/** Reinicio del teléfono: cuenta como pantalla apagada. Actualización de la app: retoma la vigilancia. */
class ArranqueReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> if (Vuelta.pendiente(ctx) != 0) Vuelta.volver(ctx)
            Intent.ACTION_MY_PACKAGE_REPLACED -> Vuelta.asegurar(ctx)
        }
        VigiaJob.programar(ctx)
    }
}
