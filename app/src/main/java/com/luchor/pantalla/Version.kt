package com.luchor.pantalla

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Número de versión del encabezado: al tocarlo, fecha y hora de la Release instalada y link al Changelog. */
object Version {
    private const val CLAVE = "fechaVersion"

    fun mostrar(act: Activity) {
        val v = Actualizador.instalada(act)
        val prefs = Tiempos.prefs(act)
        val guardada = prefs.getString(CLAVE, null)?.takeIf { it.startsWith("$v|") }?.substringAfter("|")
        val dlg = AlertDialog.Builder(act)
            .setTitle("Tiempo de Pantalla $v")
            .setMessage(guardada ?: if (v.firstOrNull()?.isDigit() == true) "Consultando la fecha…" else "Compilación de prueba")
            .setPositiveButton("Changelog") { _, _ ->
                runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$REPO/releases"))) }
            }
            .setNeutralButton("Buscar versión nueva") { _, _ -> Actualizador.buscarAhora(act) }
            .setNegativeButton("Cerrar", null)
            .show()
        if (guardada != null || v.firstOrNull()?.isDigit() != true) return
        Thread {
            val texto = runCatching { fecha(v) }.getOrNull()
            act.runOnUiThread {
                if (texto != null) prefs.edit().putString(CLAVE, "$v|$texto").apply()
                if (dlg.isShowing) dlg.setMessage(texto ?: "No se pudo consultar la fecha en GitHub")
            }
        }.start()
    }

    /** Fecha del archivo más reciente de la Release, en hora local. */
    private fun fecha(v: String): String? {
        val c = URL("https://api.github.com/repos/$REPO/releases/tags/v$v").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        try {
            if (c.responseCode != 200) return null
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val archivos = o.optJSONArray("assets")
            val fechas = (0 until (archivos?.length() ?: 0)).map { archivos!!.getJSONObject(it).optString("updated_at") }
            val iso = (fechas.filter { it.isNotBlank() }.maxOrNull() ?: o.optString("published_at")).ifBlank { return null }
            val lector = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val d: Date = lector.parse(iso) ?: return null
            return "Publicada el " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "AR")).format(d)
        } finally { c.disconnect() }
    }
}
