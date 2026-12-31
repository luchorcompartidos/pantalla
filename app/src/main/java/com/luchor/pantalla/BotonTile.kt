package com.luchor.pantalla

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Botón de Ajustes rápidos: cada toque aplica el valor siguiente de la rotación.
 * Muestra el valor en el ícono y, abajo del nombre, el que sigue. Encendido = cualquier valor que no sea el más corto.
 * Android llama a [onStartListening] cada vez que se abre el panel: ahí se lee el valor real, aunque se haya cambiado en Ajustes.
 */
class BotonTile : TileService() {

    override fun onTileAdded() = marcar(true)

    override fun onTileRemoved() = marcar(false)

    private fun marcar(agregado: Boolean) =
        Tiempos.prefs(this).edit().putBoolean("boton", agregado).apply()

    override fun onStartListening() {
        if (!Tiempos.prefs(this).getBoolean("boton", false)) marcar(true)
        Vuelta.asegurar(this)
        pintar()
    }

    override fun onClick() {
        if (!Tiempos.puede(this)) { abrirApp(); return }
        Tiempos.rotar(this)
        pintar()
    }

    private fun pintar() {
        val t = qsTile ?: return
        val ms = Tiempos.actual(this)
        val puede = Tiempos.puede(this)
        val abajo = if (puede) "Sigue: ${Tiempos.corto(Tiempos.siguiente(this, ms))}" else "Falta el permiso"
        // El valor va en el ícono: así se lee también en la fila chica del panel y con letras anchas.
        t.label = "Pantalla"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = abajo
        t.contentDescription = "Tiempo de pantalla: ${Tiempos.largo(ms)}. $abajo"
        t.icon = Icon.createWithBitmap(dibujar(ms))
        t.state = if (puede && ms != Tiempos.base(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun abrirApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(i)
    }

    /** El número arriba y la unidad abajo, en blanco: Android lo tiñe según el estado. */
    private fun dibujar(ms: Int): Bitmap {
        val lado = 144f
        val (num, unidad) = Tiempos.partes(ms)
        val bmp = Bitmap.createBitmap(lado.toInt(), lado.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        fun texto(s: String, alto: Float, base: Float) {
            p.textScaleX = 1f
            p.textSize = alto
            val ancho = p.measureText(s)
            if (ancho > lado) p.textScaleX = lado / ancho
            c.drawText(s, lado / 2, base, p)
        }
        if (unidad.isEmpty()) texto(num, 140f, 118f)
        else { texto(num, 106f, 82f); texto(unidad, 62f, 136f) }
        return bmp
    }
}
