package com.luchor.pantalla

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

const val REPO = "luchorcompartidos/pantalla"

/**
 * El tiempo de espera de la pantalla (en milisegundos) y la rotación elegida.
 * Es el mismo valor que muestra Ajustes > Pantalla > Tiempo de espera (`Settings.System.SCREEN_OFF_TIMEOUT`).
 * Todo cambio de la app (botón, widget o pantalla principal) pasa por [aplicar].
 */
object Tiempos {
    const val SEG = 1000
    const val MIN = 60 * SEG
    const val HORA = 60 * MIN

    /** Los que ofrece Ajustes en el Moto g84 (Android 15). */
    val DEL_SISTEMA = listOf(15 * SEG, 30 * SEG, MIN, 2 * MIN, 5 * MIN, 10 * MIN, 30 * MIN)
    val POR_DEFECTO = listOf(30 * SEG, 10 * MIN, 30 * MIN)

    fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences("pantalla", Context.MODE_PRIVATE)

    // ---------- Rotación ----------

    /** Valores de la rotación, siempre de menor a mayor. */
    fun lista(ctx: Context): List<Int> =
        prefs(ctx).getString("valores", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            ?.filter { it > 0 }?.distinct()?.sorted()?.takeIf { it.size >= 2 } ?: POR_DEFECTO

    fun guardarLista(ctx: Context, valores: Collection<Int>) =
        prefs(ctx).edit().putString("valores", valores.distinct().sorted().joinToString(",")).apply()

    /** El más corto de la rotación: el valor «de reposo». */
    fun base(ctx: Context): Int = lista(ctx).first()

    /** El que sigue a [desde]; después del último vuelve al primero. Si [desde] no está en la rotación, el primero. */
    fun siguiente(ctx: Context, desde: Int = actual(ctx)): Int {
        val l = lista(ctx)
        val i = l.indexOf(desde)
        return if (i < 0) l.first() else l[(i + 1) % l.size]
    }

    // ---------- Valor del sistema ----------

    fun puede(ctx: Context): Boolean = Settings.System.canWrite(ctx)

    fun actual(ctx: Context): Int =
        Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30 * SEG)

    /** Escribe el valor en Ajustes y pone al día el widget y la vuelta automática. */
    fun aplicar(ctx: Context, ms: Int): Boolean {
        if (!puede(ctx)) return false
        val ok = runCatching {
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
        }.getOrDefault(false)
        if (ok) {
            Vuelta.despuesDeAplicar(ctx, ms)
            WidgetPantalla.actualizar(ctx)
        }
        return ok
    }

    fun rotar(ctx: Context): Boolean = aplicar(ctx, siguiente(ctx))

    // ---------- Textos ----------

    fun largo(ms: Int): String = when {
        ms >= 24 * HORA -> "Sin límite"
        ms >= HORA && ms % HORA == 0 -> plural(ms / HORA, "hora")
        ms > HORA -> "${ms / HORA} h ${ms % HORA / MIN} min"
        ms >= MIN && ms % MIN == 0 -> plural(ms / MIN, "minuto")
        ms > MIN -> "${ms / MIN} min ${ms % MIN / SEG} s"
        else -> plural(ms / SEG, "segundo")
    }

    fun corto(ms: Int): String = partes(ms).let { (n, u) -> if (u.isEmpty()) n else "$n $u" }

    /** Número y unidad por separado, para dibujar el ícono del botón. */
    fun partes(ms: Int): Pair<String, String> = when {
        ms >= 24 * HORA -> "∞" to ""
        ms >= HORA && ms % HORA == 0 -> "${ms / HORA}" to "h"
        ms > HORA -> "%d:%02d".format(ms / HORA, ms % HORA / MIN) to "h"
        ms >= MIN && ms % MIN == 0 -> "${ms / MIN}" to "min"
        ms > MIN -> "%d:%02d".format(ms / MIN, ms % MIN / SEG) to "min"
        else -> "${ms / SEG}" to "s"
    }

    private fun plural(n: Int, unidad: String) = if (n == 1) "1 $unidad" else "$n ${unidad}s"
}
