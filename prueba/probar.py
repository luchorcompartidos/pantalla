#!/usr/bin/env python3
"""Prueba de Tiempo de Pantalla en un emulador (la corre .github/workflows/probar.yml)."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK = sys.argv[1]
PKG = "com.luchor.pantalla"
TILE = f"{PKG}/.BotonTile"
CAP = "prueba/capturas"
os.makedirs(CAP, exist_ok=True)
fallas = []


def adb(*a, ok=True):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, timeout=120)
    return (r.stdout + r.stderr).strip()


def sh(c):
    return adb("shell", c)


def valor():
    return int(sh("settings get system screen_off_timeout"))


def poner(ms):
    sh(f"settings put system screen_off_timeout {ms}")
    time.sleep(1)


def ver(nombre, real, esperado):
    bien = real == esperado
    print(("OK    " if bien else "FALLA ") + f"{nombre}: {real}" + ("" if bien else f" (se esperaba {esperado})"), flush=True)
    if not bien:
        fallas.append(nombre)


def captura(n):
    with open(f"{CAP}/{n}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def nodos():
    for _ in range(4):
        sh("uiautomator dump /sdcard/v.xml")
        x = sh("cat /sdcard/v.xml")
        i = x.find("<?xml")
        if i >= 0:
            try:
                return [n.attrib for n in ET.fromstring(x[i:]).iter("node")]
            except ET.ParseError:
                pass
        time.sleep(1)
    return []


def textos():
    return [n["text"] for n in nodos() if n.get("text")]


def buscar(rx, clase=None):
    for n in nodos():
        if re.search(rx, n.get("text", "")) or re.search(rx, n.get("content-desc", "")):
            if clase is None or clase in n["class"]:
                return n
    return None


def tocar(rx, clase=None, bajar=0):
    for i in range(bajar + 1):
        n = buscar(rx, clase)
        if n:
            a, b, c, d = map(int, re.findall(r"\d+", n["bounds"]))
            if d - b > 20:
                sh(f"input tap {(a + c) // 2} {(b + d) // 2}")
                time.sleep(1.5)
                return True
        if i < bajar:
            sh("input swipe 500 1700 500 900 400")
            time.sleep(1)
    print("  (no se encontró", rx, "en", textos()[:40], ")")
    return False


def abrir():
    for _ in range(3):
        o = sh(f"am start -W -n {PKG}/.MainActivity")
        time.sleep(2)
        if any(n["package"] == PKG for n in nodos()):
            return
        print("  (no quedó al frente)", o.replace("\n", " | ")[:300], textos()[:6])
        sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(3)


def cerrar_panel():
    for _ in range(3):
        sh("cmd statusbar collapse")
        time.sleep(1)
        if not any(n["package"] == "com.android.systemui" and n["text"] in ("Bluetooth", "Internet") for n in nodos()):
            return
        sh("input keyevent 4")
        time.sleep(1)
    print("  (el panel no se cerró)")


def toque(veces=1):
    """Abre el panel, toca el botón y lo cierra (con el panel cerrado Android no garantiza el toque)."""
    sh("cmd statusbar expand-settings")
    time.sleep(2.5)
    sh("; ".join([f"cmd statusbar click-tile {TILE}"] * veces))
    time.sleep(1.5)
    cerrar_panel()


def en_panel():
    return [n.get("content-desc") or n["text"] for n in nodos()
            if re.search("Pantalla|Tiempo de pantalla|Sigue", n.get("content-desc", "") + n.get("text", ""))]


def servicio():
    return "VueltaService" in sh(f"dumpsys activity services {PKG}")


def notificacion():
    return bool(re.search(r"pkg=" + PKG, sh("dumpsys notification --noredact").split("Notification List:")[-1][:6000]))


def revisar_registro(cuando):
    log = adb("logcat", "-d", "-v", "brief")
    malas = [l for l in log.splitlines() if "W/Pantalla" in l or "Process: " + PKG in l or ("ANR in" in l and PKG in l)]
    ver("sin cierres ni avisos propios " + cuando, malas, [])
    for l in malas:
        i = log.find(l)
        print(log[max(0, i - 300):i + 2500])


adb("wait-for-device")
print(adb("install", "-r", APK))
sh("logcat -c")
sh("svc power stayon true")      # que no se apague sola con 30 s puestos; la tecla de apagado sigue andando
sh("settings put global hide_error_dialogs 1")      # avisos de otras apps del emulador
time.sleep(20)

print("== Sin permiso ==")
poner(600000)
abrir()
captura("01-sin-permiso")
ver("pide el permiso", bool(buscar("Falta un permiso")), True)
ver("«Dar permiso» abre Ajustes", tocar("^Dar permiso$") and "com.android.settings" in sh("dumpsys activity activities | grep -m1 -i resumedactivity"), True)
captura("02-permiso-android")
sh("input keyevent 4")
sh(f"appops set {PKG} WRITE_SETTINGS allow")

print("== Pantalla principal ==")
abrir()
captura("03-principal")
print("  ", textos())
ver("botón principal pasa a 30 min", tocar("^Pasar a 30 minutos$") and valor(), 1800000)
ver("pastilla 10 min aplica directo", tocar("^10 min$") and valor(), 600000)

print("== Agregar el botón desde la app ==")
tocar("^Agregar el botón$", bajar=4)
captura("04-agregar-boton")
print("  diálogo:", textos()[:12])
if not tocar("^(Add tile|Add|Agregar)$"):
    sh(f"cmd statusbar add-tile {TILE}")
time.sleep(2)
ver("botón agregado", TILE.split("/")[0] in sh("settings get secure sysui_qs_tiles"), True)

print("== Botón de Ajustes rápidos ==")
# Primero en el panel, como lo dejaría una persona: fuera de la página a la vista Android no garantiza el toque.
print("  ", sh(f"cmd statusbar set-tiles 'custom({TILE}),internet,bt,flashlight,dnd,alarm,airplane'"))
sh("input keyevent 3"); time.sleep(2)
sh("cmd statusbar expand-settings"); time.sleep(3)
captura("05-panel-10min"); print("  ", en_panel())
sh(f"cmd statusbar click-tile {TILE}"); time.sleep(1.5)
ver("toque 1", valor(), 1800000); captura("06-panel-30min"); print("  ", en_panel())
sh(f"cmd statusbar click-tile {TILE}"); time.sleep(1.5)
ver("toque 2", valor(), 30000); captura("07-panel-30s"); print("  ", en_panel())
ver("toque con el dedo", tocar("Tiempo de pantalla: 30 segundos") and valor(), 600000)
cerrar_panel()
poner(300000)
toque(); ver("valor ajeno (5 min) vuelve a 30 s", valor(), 30000)

print("== Vuelta automática ==")
ver("servicio apagado por defecto", servicio(), False)
abrir()
ver("interruptor", tocar("al apagar la pantalla", "Switch", bajar=4), True)
captura("08-vuelta")
print("  tras activar:", textos()[:8])
tocar("^(Allow|Permitir)$")
sh("input keyevent 3")
toque(); ver("toque con vuelta activa", valor(), 600000)
ver("servicio en marcha", servicio(), True)
ver("notificación a la vista", notificacion(), True)
sh("cmd statusbar expand-notifications"); time.sleep(2); captura("09-notificacion"); cerrar_panel()
sh("input keyevent 223"); time.sleep(3)
ver("pantalla apagada: vuelve a 30 s", valor(), 30000)
ver("servicio terminado", servicio(), False)
sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(2)
toque(); toque(); ver("10 min y 30 min", valor(), 1800000)
poner(120000)
sh("input keyevent 223"); time.sleep(3)
ver("cambio a mano en Ajustes: se respeta", valor(), 120000)
ver("servicio terminado tras cambio a mano", servicio(), False)
sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(2)
poner(30000)
toque(7); time.sleep(1)
ver("7 toques seguidos", valor(), 600000)
sh("cmd statusbar expand-notifications"); time.sleep(2)
if not buscar("^Volver ahora$"):
    tocar("^Expand$|^Expandir$")
ver("«Volver ahora» en la notificación", tocar("^Volver ahora$") and valor(), 30000)
captura("10-volver-ahora")
cerrar_panel()

print("== Widget ==")
abrir()
for _ in range(3):
    sh("input swipe 500 1700 500 600 300"); time.sleep(1)
tocar("^Agregar el widget$")
captura("11-agregar-widget")
print("  diálogo:", textos()[:12])
tocar("^(Add to home screen|Add automatically|Agregar.*)$")
sh("input keyevent 3"); time.sleep(2)
captura("12-inicio-widget")
w = [t for t in textos() if "Sigue" in t or re.fullmatch(r"\d+ (s|min)", t)]
ver("widget en 30 s", w, ["30 s", "Sigue: 10 min"])
ver("toque del widget", tocar("^Sigue: ") and valor(), 600000)
ver("servicio desde el widget", servicio(), True)
captura("13-widget-10min")
poner(300000); time.sleep(4)
w = [t for t in textos() if "Sigue" in t or re.fullmatch(r"\d+ (s|min)", t)]
ver("widget sigue un cambio hecho en Ajustes", w, ["5 min", "Sigue: 30 s"])
poner(120000); time.sleep(4)
w = [t for t in textos() if "Sigue" in t or re.fullmatch(r"\d+ (s|min)", t)]
ver("widget, segundo cambio", w, ["2 min", "Sigue: 30 s"])

print("== Valores editables ==")
abrir()
sh("input swipe 500 900 500 2200 200"); sh("input swipe 500 900 500 2200 200"); time.sleep(1)
tocar("^5 minutos$", "CheckBox", bajar=3)
tocar("^Agregar otro valor$", bajar=3)
sh("input text 1"); time.sleep(1)
tocar("^horas$"); captura("14-otro-valor")
tocar("^(Agregar|AGREGAR)$")
time.sleep(1)
sh("input swipe 500 900 500 2200 200"); sh("input swipe 500 900 500 2200 200"); time.sleep(1)
captura("15-valores")
poner(30000)
r = []
for _ in range(5):
    toque(); r.append(valor())
ver("rotación editada", r, [300000, 600000, 1800000, 3600000, 30000])

print("== Android mata la app / arranque ==")
adb("root"); time.sleep(3); adb("wait-for-device")
toque(); ver("5 min antes de matar la app", valor(), 300000)
sh(f"kill -9 $(pidof {PKG})"); time.sleep(10)
print("   servicio repuesto por Android:", servicio())
toque(); ver("sigue andando después", valor(), 600000)
ver("servicio en marcha después", servicio(), True)
sh(f"am broadcast -a android.intent.action.BOOT_COMPLETED -n {PKG}/.ArranqueReceiver"); time.sleep(3)
ver("al reiniciar vuelve a 30 s", valor(), 30000)
ver("servicio terminado al reiniciar", servicio(), False)
abrir(); ver("la app abre después", bool(buscar("^Pasar a 5 minutos$")), True)

print("== Reinicio (el emulador pisa el tiempo de espera al arrancar: acá solo se mira el widget) ==")
revisar_registro("antes de reiniciar")
adb("reboot"); time.sleep(20)
adb("wait-for-device")
for _ in range(60):
    if sh("getprop sys.boot_completed") == "1":
        break
    time.sleep(3)
time.sleep(40)
sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(1); sh("input keyevent 3"); time.sleep(3)
ver("vigilancia del widget programada", "VigiaJob" in sh(f"dumpsys jobscheduler {PKG}"), True)
poner(600000); time.sleep(5)
if not buscar("^Sigue: "):
    sh("input swipe 900 1100 150 1100 200"); time.sleep(2)      # el widget quedó en la segunda página del inicio
captura("16-inicio-tras-reiniciar")
ver("widget al día después de reiniciar", [t for t in textos() if "Sigue" in t], ["Sigue: 30 min"])

print("== Modo oscuro ==")
sh("cmd uimode night yes"); time.sleep(2)
sh("input keyevent 3"); time.sleep(1); captura("17-inicio-oscuro")
abrir(); captura("18-oscuro")
sh("cmd statusbar expand-settings"); time.sleep(3); captura("19-panel-oscuro"); sh("cmd statusbar collapse")

revisar_registro("al final")
print(f"\nRESULTADO: {len(fallas)} falla(s) {fallas}")
sys.exit(1 if fallas else 0)
