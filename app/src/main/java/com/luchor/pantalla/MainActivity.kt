package com.luchor.pantalla

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Única pantalla: valor actual, permiso, valores de la rotación, vuelta automática y accesos (botón y widget). */
class MainActivity : Activity() {
    private lateinit var cuerpo: LinearLayout
    private val observador = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = armar()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cuerpo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.fondo))
            isFillViewport = true
            addView(cuerpo, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        })
    }

    override fun onResume() {
        super.onResume()
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_OFF_TIMEOUT), false, observador)
        Vuelta.asegurar(this)
        WidgetPantalla.actualizar(this)          // por si recién se dio el permiso
        armar()
        Actualizador.mostrada(this)
    }

    override fun onPause() {
        contentResolver.unregisterContentObserver(observador)
        Actualizador.oculta(this)
        super.onPause()
    }

    // ---------- Pantalla ----------

    private fun armar() {
        cuerpo.removeAllViews()
        encabezado()
        if (!Tiempos.puede(this)) permiso()
        ahora()
        valores()
        vuelta()
        accesos()
    }

    private fun encabezado() {
        val fila = fila()
        fila.addView(texto("Tiempo de Pantalla", 22f, R.color.texto, negrita = true), peso())
        fila.addView(texto(Actualizador.instalada(this).let { if (it[0].isDigit()) "v$it" else it }, 13f, R.color.acento).apply {
            setPadding(dp(12), dp(14), dp(4), dp(14))
            contentDescription = "Versión $text"
            setOnClickListener { Version.mostrar(this@MainActivity) }
        })
        cuerpo.addView(fila, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun permiso() = tarjeta(R.color.tarjeta_aviso) {
        addView(texto("Falta un permiso", 17f, R.color.texto, negrita = true))
        addView(texto("Para cambiar el tiempo de espera, Android pide habilitar una sola vez «Modificar ajustes del sistema» " +
            "para esta app. Se usa solo para ese valor.", 14f, R.color.texto_suave), arriba(4))
        addView(boton("Dar permiso", lleno = true) { pedirPermiso() }, arriba(12))
    }

    private fun pedirPermiso() {
        runCatching { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)) } }
    }

    private fun ahora() = tarjeta {
        val ms = Tiempos.actual(this@MainActivity)
        val sigue = Tiempos.siguiente(this@MainActivity, ms)
        addView(texto("La pantalla se apaga a los", 14f, R.color.texto_suave))
        addView(texto(Tiempos.largo(ms), 34f, R.color.texto, negrita = true))
        // La rotación, en orden: tocar un valor lo aplica directo.
        val pastillas = Renglones(this@MainActivity, dp(8))
        Tiempos.lista(this@MainActivity).forEach { v ->
            pastillas.addView(pastilla(Tiempos.corto(v), v == ms) { aplicar { Tiempos.aplicar(this@MainActivity, v) } })
        }
        addView(pastillas, arriba(10))
        addView(boton("Pasar a ${Tiempos.largo(sigue)}", lleno = true) { aplicar { Tiempos.rotar(this@MainActivity) } }, arriba(14))
    }

    private fun aplicar(accion: () -> Boolean) {
        if (!Tiempos.puede(this)) pedirPermiso()
        else if (!accion()) avisar("Android no dejó cambiar el valor")
        else armar()
    }

    private fun valores() = tarjeta {
        val lista = Tiempos.lista(this@MainActivity)
        addView(texto("Valores de la rotación", 17f, R.color.texto, negrita = true))
        addView(texto("Cada toque pasa al siguiente, de menor a mayor. Después del último vuelve a " +
            "${Tiempos.largo(lista.first())}.", 14f, R.color.texto_suave), arriba(4))
        (Tiempos.DEL_SISTEMA + lista).distinct().sorted().forEach { v ->
            addView(CheckBox(this@MainActivity).apply {
                text = Tiempos.largo(v)
                textSize = 16f
                setTextColor(getColor(R.color.texto))
                buttonTintList = tintes()
                minHeight = dp(48)
                setPadding(dp(8), 0, 0, 0)
                isChecked = v in lista
                setOnClickListener { marcar(v, isChecked) }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        addView(boton("Agregar otro valor") { otroValor() }, arriba(8))
    }

    private fun marcar(v: Int, si: Boolean) {
        val nueva = Tiempos.lista(this).let { if (si) it + v else it - v }
        if (nueva.size < 2) avisar("La rotación necesita al menos 2 valores")
        else guardarLista(nueva)
        armar()
    }

    private fun guardarLista(nueva: List<Int>) {
        Tiempos.guardarLista(this, nueva)
        // El valor más corto pudo cambiar: la vuelta automática y el widget se recalculan.
        if (Vuelta.pendiente(this) != 0) Vuelta.despuesDeAplicar(this, Tiempos.actual(this))
        WidgetPantalla.actualizar(this)
    }

    private fun otroValor() {
        val numero = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Cantidad"
            textSize = 20f
        }
        val unidades = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        listOf("segundos" to Tiempos.SEG, "minutos" to Tiempos.MIN, "horas" to Tiempos.HORA).forEach { (n, u) ->
            unidades.addView(RadioButton(this).apply { text = n; id = u; buttonTintList = tintes() })
        }
        unidades.check(Tiempos.MIN)
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(numero, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(unidades, arriba(8))
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("Agregar otro valor")
            .setView(caja)
            .setPositiveButton("Agregar", null)
            .setNegativeButton("Cancelar", null)
            .show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val ms = (numero.text.toString().toLongOrNull() ?: 0L) * unidades.checkedRadioButtonId
            if (ms < 10 * Tiempos.SEG || ms > 12L * Tiempos.HORA) numero.error = "Entre 10 segundos y 12 horas"
            else {
                guardarLista((Tiempos.lista(this) + ms.toInt()).distinct())
                dlg.dismiss()
                armar()
            }
        }
        numero.requestFocus()
    }

    private fun vuelta() = tarjeta {
        val base = Tiempos.largo(Tiempos.base(this@MainActivity))
        val fila = fila()
        fila.addView(texto("Volver a $base al apagar la pantalla", 17f, R.color.texto, negrita = true), peso())
        fila.addView(Switch(this@MainActivity).apply {
            isChecked = Vuelta.activa(this@MainActivity)
            thumbTintList = tintes()
            trackTintList = tintes()
            contentDescription = "Volver a $base al apagar la pantalla"
            setPadding(dp(12), dp(8), 0, dp(8))
            setOnClickListener {
                Vuelta.configurar(this@MainActivity, isChecked)
                if (isChecked && Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        })
        addView(fila)
        addView(texto("Si pusiste un tiempo más largo desde el botón, el widget o acá, vuelve solo cuando la pantalla se apaga. " +
            "Mientras tanto se ve una notificación con «Volver ahora». Lo que cambies a mano en Ajustes no se toca.",
            14f, R.color.texto_suave), arriba(4))
    }

    private fun accesos() = tarjeta {
        addView(texto("Dónde usarlo", 17f, R.color.texto, negrita = true))
        val puesto = Tiempos.prefs(this@MainActivity).getBoolean("boton", false)
        addView(texto(if (puesto) "✓ El botón está en Ajustes rápidos. Mantenelo apretado para abrir esta pantalla."
            else "Botón en Ajustes rápidos: el panel que se abre bajando desde arriba.", 14f, R.color.texto_suave), arriba(8))
        if (!puesto) addView(boton("Agregar el botón", lleno = true) { agregarBoton() }, arriba(8))
        val hay = WidgetPantalla.ids(this@MainActivity).size
        addView(texto(if (hay > 0) "✓ El widget está en la pantalla de inicio." else "Widget en la pantalla de inicio.",
            14f, R.color.texto_suave), arriba(14))
        if (hay == 0) addView(boton("Agregar el widget") { agregarWidget() }, arriba(8))
    }

    private fun agregarBoton() {
        if (Build.VERSION.SDK_INT < 33) {
            AlertDialog.Builder(this)
                .setTitle("Agregar el botón")
                .setMessage("1. Bajá dos veces desde el borde de arriba.\n2. Tocá el lápiz (Editar).\n" +
                    "3. Buscá «Tiempo de pantalla» y arrastralo a la zona de arriba.")
                .setPositiveButton("Entendido", null).show()
            return
        }
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, BotonTile::class.java), getString(R.string.boton),
            Icon.createWithResource(this, R.drawable.ic_pantalla), mainExecutor
        ) { r ->
            if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                Tiempos.prefs(this).edit().putBoolean("boton", true).apply()
                armar()
            } else if (r >= 1000) avisar("Android no pudo agregarlo: sumalo con el lápiz del panel")
        }
    }

    private fun agregarWidget() {
        val m = AppWidgetManager.getInstance(this)
        val ok = m.isRequestPinAppWidgetSupported &&
            m.requestPinAppWidget(ComponentName(this, WidgetPantalla::class.java), null, null)
        if (!ok) avisar("Mantené apretada la pantalla de inicio, elegí Widgets y buscá «Tiempo de Pantalla»")
    }

    // ---------- Piezas ----------

    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()

    private fun avisar(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun fila() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

    private fun peso() = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)

    private fun arriba(n: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(n) }

    private fun texto(s: String, tam: Float, color: Int, negrita: Boolean = false) = TextView(this).apply {
        text = s
        textSize = tam
        setTextColor(getColor(color))
        if (negrita) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun tarjeta(color: Int = R.color.tarjeta, llenar: LinearLayout.() -> Unit) {
        val t = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply { setColor(getColor(color)); cornerRadius = dp(22).toFloat() }
        }
        t.llenar()
        cuerpo.addView(t, arriba(10))
    }

    private fun forma(relleno: Int?, borde: Int?) = GradientDrawable().apply {
        cornerRadius = dp(24).toFloat()
        setColor(if (relleno != null) getColor(relleno) else 0)
        if (borde != null) setStroke(dp(1), getColor(borde))
    }

    private fun tocable(v: View, relleno: Int?, borde: Int?) {
        v.background = RippleDrawable(ColorStateList.valueOf(getColor(R.color.toque)), forma(relleno, borde), forma(R.color.texto, null))
    }

    private fun boton(s: String, lleno: Boolean = false, accion: () -> Unit) =
        texto(s, 15f, if (lleno) R.color.sobre_acento else R.color.acento, negrita = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            tocable(this, if (lleno) R.color.acento else null, if (lleno) null else R.color.acento)
            accessibilityDelegate = comoBoton
            setOnClickListener { accion() }
        }

    private fun pastilla(s: String, activa: Boolean, accion: () -> Unit) =
        texto(s, 15f, if (activa) R.color.sobre_acento else R.color.texto, negrita = activa).apply {
            gravity = Gravity.CENTER
            minHeight = dp(40)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            tocable(this, if (activa) R.color.acento else null, if (activa) null else R.color.borde)
            isSelected = activa
            accessibilityDelegate = comoBoton
            setOnClickListener { accion() }
        }

    private val comoBoton = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(v: View, i: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(v, i)
            i.className = "android.widget.Button"
        }
    }

    private fun tintes() = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(getColor(R.color.acento), getColor(R.color.borde))
    )
}

/** Acomoda las pastillas en renglones: las que no entran pasan abajo. */
class Renglones(act: Activity, private val aire: Int) : ViewGroup(act) {
    override fun onMeasure(w: Int, h: Int) {
        val ancho = MeasureSpec.getSize(w)
        setMeasuredDimension(ancho, recorrer(ancho) { v, _, _ ->
            v.measure(MeasureSpec.makeMeasureSpec(ancho, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
        })
    }

    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        recorrer(r - l) { v, x, y -> if (x >= 0) v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight) }
    }

    /** Llama a [f] antes de medir (x = -1) y con la posición final; devuelve el alto total. */
    private fun recorrer(ancho: Int, f: (View, Int, Int) -> Unit): Int {
        var x = 0; var y = 0; var alto = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            f(v, -1, 0)
            if (x > 0 && x + v.measuredWidth > ancho) { x = 0; y += alto + aire; alto = 0 }
            f(v, x, y)
            x += v.measuredWidth + aire
            alto = maxOf(alto, v.measuredHeight)
        }
        return y + alto
    }
}
