# DESARROLLO — Tiempo de Pantalla

> Se carga solo en cada chat (lo importa `CLAUDE.md`). Por eso: **corto**, solo lo vigente.
> Lo terminado y el historial van a `CHANGELOG.md`. Lecciones para otras apps: `plantilla/GUIA-TECNICA.md` del repo home.

---

## 1. Ficha rápida
| Campo | Valor |
|---|---|
| App | Tiempo de Pantalla |
| Repo | luchorcompartidos/pantalla |
| URL publicada | — (APK: https://github.com/luchorcompartidos/pantalla/releases/latest/download/pantalla.apk) |
| Tipo | Android APK (Kotlin nativo, sin librerías, pantalla armada con código) |
| Estado | Prototipo |
| Última versión (Release) | ninguna todavía (la primera es v0.0.1) |
| Se conecta con | ninguno (solo GitHub para buscar e instalar la versión nueva) |
| Dispositivos viejos (Android 5/6) | No (los botones de Ajustes rápidos existen desde Android 7; la app pide 8.0) |
| Guías del repo home que aplican | ESTANDAR-VERSIONES.md (APK nativo), GUIA-TECNICA.md (secciones «Entorno de Claude para probar» y «Android nativo») |

## 2. Etapa actual
**Etapa 1 — Primera versión (v0.0.1)**
- Objetivo: cambiar con un toque el tiempo de espera de la pantalla, rotando entre 30 s, 10 min y 30 min.
- En curso: programada y probada en emulador (Android 15). Falta cargar la clave de firma y publicar.

## 3. Pendientes (en orden: el primero es la próxima tarea)
1. Publicar v0.0.1 — el usuario carga los Secrets `KEYSTORE_B64` y `KEYSTORE_PASS` (Settings → Secrets and variables → Actions); después, commit con `[patch]` o Actions → Compilar APK → Run workflow → `patch`. Listo cuando: existe la Release v0.0.1 con `pantalla.apk`.
2. Prueba del usuario en el Moto g84 (Android 15) — listo cuando: instala; «Dar permiso» lleva a «Modificar ajustes del sistema»; «Agregar el botón» lo suma al panel; cada toque rota 30 s → 10 min → 30 min y Ajustes → Pantalla muestra lo mismo; el número del ícono se lee bien; el widget se agrega, rota y sigue los cambios hechos en Ajustes; con «Volver a 30 segundos al apagar la pantalla» activado, al apagar vuelve a 30 s y la notificación se va.
3. Sumar la fila en «Accesos» de Mi Panel (la carga el usuario; URL `github-apk:luchorcompartidos/pantalla`).

## 4. Decisiones vigentes
- 2026-12-31 Alcance: opción B (completa). Botón, widget, valores editables y vuelta automática. Rotación siempre de menor a mayor; un valor que no está en la rotación (cambiado a mano) pasa al más corto.
- 2026-12-31 Botón (`BotonTile.kt`): el valor va dibujado en el ícono y abajo «Sigue: …», porque «Pantalla 10 min» se cortaba. `TOGGLEABLE_TILE` saca la flecha «>». Encendido = cualquier valor que no sea el más corto. Mantenerlo apretado abre la app.
- 2026-12-31 Vuelta automática (`Vuelta.kt`): apagada de fábrica. Android avisa que la pantalla se apagó solo a un proceso vivo, así que corre un servicio con notificación **únicamente** mientras hay un valor largo puesto desde la app. Si después se cambia a mano en Ajustes, se respeta. Reiniciar el teléfono cuenta como pantalla apagada. Nunca usar `stopService()`: si el arranque todavía no se entregó, Android cierra la app (ver comentarios del archivo).
- 2026-12-31 Widget (`WidgetPantalla.kt`): se entera de los cambios hechos en Ajustes con un `JobScheduler` atado a ese dato (`addTriggerContentUri`), sin nada corriendo de fondo; hay que volver a programarlo en cada disparo y al reiniciar.
- 2026-12-31 Firma: clave propia (EC P-256) en los Secrets del repo; `compilar.yml` controla su huella y no publica una Release sin ella. La clave nunca va al repo.

## 5. Datos técnicos de esta app
- Archivos (`com.luchor.pantalla`): `Tiempos.kt` (valor del sistema, rotación, textos; todo cambio pasa por `aplicar`), `BotonTile.kt`, `WidgetPantalla.kt` (widget, `RotarReceiver`, `VigiaJob`), `Vuelta.kt` (`VueltaService`, `ArranqueReceiver`), `MainActivity.kt` (única pantalla), `Version.kt` (fecha y Changelog), `Actualizador.kt` (igual que DiskAlert / WAMedia).
- Permiso clave: `WRITE_SETTINGS` («Modificar ajustes del sistema»), se da una vez a mano.
- Colores: los del fondo de pantalla en Android 12+ (`values-v31`); en modo oscuro, `values-night-*`. Lo que esté en `values-v35` hay que repetirlo en `values-night-v35`.
- Cómo se publica: push a `main` con `[patch]` / `[minor]` / `[major]` → `compilar.yml` compila y crea la Release.
- Cómo se prueba: `[emulador]` en el mensaje del commit → `probar.yml` corre `prueba/probar.py` en Android 15 (unos 10 min); resultado en el registro y capturas en la rama `capturas-prueba` (se pisa sola, no borrarla).
- Releases: según `ESTANDAR-VERSIONES.md` del repo home.
