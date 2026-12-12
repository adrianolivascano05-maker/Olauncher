#!/usr/bin/env python3
"""Drives the launcher on the CI emulator with adb and saves a screenshot of every step.

Not a pass/fail test: it is a way to look at the real app. Each step saves
NN_name.png and NN_name.xml (the UI tree) into the output directory; logcat of the
app goes to logcat.txt, so a crash or a caught exception is visible afterwards.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "app.olauncher.personal"
OUT = sys.argv[1] if len(sys.argv) > 1 else "shots"
step_no = 0
EMPTY = (900, 1400)


def adb(*args, check=False, timeout=60):
    return subprocess.run(["adb", *args], capture_output=True, timeout=timeout, check=check)


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout).stdout.decode(errors="replace")


def dump():
    """The current UI tree as a list of nodes (dicts of attributes, with 'box' = l,t,r,b)."""
    for _ in range(3):
        sh("uiautomator dump /sdcard/ui.xml")
        raw = adb("exec-out", "cat", "/sdcard/ui.xml").stdout
        try:
            root = ET.fromstring(raw)
        except ET.ParseError:
            time.sleep(1)
            continue
        nodes = []
        for n in root.iter("node"):
            a = dict(n.attrib)
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", a.get("bounds", ""))
            a["box"] = tuple(map(int, m.groups())) if m else (0, 0, 0, 0)
            nodes.append(a)
        return nodes, raw
    return [], b""


def shot(name):
    global step_no
    step_no += 1
    base = f"{OUT}/{step_no:02d}_{name}"
    png = adb("exec-out", "screencap", "-p").stdout
    open(base + ".png", "wb").write(png)
    nodes, raw = dump()
    open(base + ".xml", "wb").write(raw)
    texts = [n["text"] for n in nodes if n.get("text")]
    print(f"[{step_no:02d}] {name}: {texts[:40]}", flush=True)
    return nodes


def find(nodes, text=None, rid=None, contains=None, cls=None):
    for n in nodes:
        if text is not None and n.get("text", "").lower() != text.lower():
            continue
        if contains is not None and contains.lower() not in (n.get("text", "") + " " + n.get("content-desc", "")).lower():
            continue
        if rid is not None and not n.get("resource-id", "").endswith("/" + rid):
            continue
        if cls is not None and cls not in n.get("class", ""):
            continue
        return n
    return None


def center(n):
    l, t, r, b = n["box"]
    return (l + r) // 2, (t + b) // 2


def tap(n_or_xy):
    x, y = center(n_or_xy) if isinstance(n_or_xy, dict) else n_or_xy
    sh(f"input tap {x} {y}")
    time.sleep(1.2)


def long_press(n_or_xy, ms=900):
    x, y = center(n_or_xy) if isinstance(n_or_xy, dict) else n_or_xy
    sh(f"input swipe {x} {y} {x} {y} {ms}")
    time.sleep(1.5)


def swipe(x1, y1, x2, y2, ms=180):
    sh(f"input swipe {x1} {y1} {x2} {y2} {ms}")
    time.sleep(1.8)


def tap_any(nodes, *labels):
    """Taps the first node whose text matches one of the labels. True if one was found."""
    for label in labels:
        n = find(nodes, text=label)
        if n:
            tap(n)
            return True
    return False


def answer_dialogs(name):
    """Permission and 'allow widgets' prompts: accept them, saving a shot of each."""
    for _ in range(4):
        nodes, _raw = dump()
        if find(nodes, rid="permission_allow_button") or find(nodes, text="Allow") or find(nodes, text="Permitir") \
                or find(nodes, text="Create") or find(nodes, text="Crear") or find(nodes, contains="Always allow"):
            shot(name + "_prompt")
            n = find(nodes, contains="Always allow")
            if n and n.get("checkable") == "true":
                tap(n)
                nodes, _raw = dump()
            n = find(nodes, rid="permission_allow_button")
            if n:
                tap(n)
            else:
                tap_any(nodes, "Allow", "Permitir", "Create", "Crear", "OK")
            time.sleep(1.5)
        else:
            return


def home():
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)


def main():
    size = sh("wm size")
    m = re.search(r"(\d+)x(\d+)", size)
    W, H = (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)
    print("screen", W, H, flush=True)
    global EMPTY
    EMPTY = (int(W * 0.9), int(H * 0.62))

    sh(f"cmd locale set-app-locales {PKG} --locales es-ES")
    for attempt in range(8):
        out = sh(f"cmd package set-home-activity {PKG}/app.olauncher.MainActivity")
        print("set-home:", out.strip(), flush=True)
        if "Success" in out:
            break
        time.sleep(5)
    sh("logcat -c")
    home()
    answer_dialogs("first")
    # First start can leave a system screen on top: go home until our clock is there
    for _ in range(6):
        nodes, _raw = dump()
        if find(nodes, rid="clock"):
            break
        sh("input keyevent KEYCODE_BACK")
        home()
        answer_dialogs("first")
    shot("home_first")

    # --- App drawer by swiping right-to-left
    swipe(int(W * 0.85), int(H * 0.55), int(W * 0.15), int(H * 0.55))
    nodes = shot("drawer_swipe_left")
    in_drawer = find(nodes, rid="recyclerView") is not None
    print("drawer open:", in_drawer, flush=True)
    sh("input keyevent KEYCODE_BACK")  # hide keyboard if shown
    time.sleep(1)
    nodes = shot("drawer_no_keyboard")
    if find(nodes, rid="recyclerView") is None:
        swipe(int(W * 0.85), int(H * 0.55), int(W * 0.15), int(H * 0.55))
        nodes = shot("drawer_again")

    # --- Scroll the list
    swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.3), 300)
    shot("drawer_scrolled")
    swipe(W // 2, int(H * 0.35), W // 2, int(H * 0.7), 300)
    nodes = shot("drawer_scrolled_back")

    # --- Favourite three apps from the long-press menu
    wanted = ["Calendar", "Calendario", "Camera", "Cámara", "Chrome", "Clock", "Reloj", "Contacts", "Contactos",
              "Files", "Maps", "Messages", "Mensajes", "Phone", "Teléfono", "Photos", "Fotos", "Settings", "Ajustes"]
    done = 0
    for label in wanted:
        if done >= 4:
            break
        nodes, _raw = dump()
        n = find(nodes, text=label, rid="appTitle")
        if not n:
            continue
        long_press(n)
        nodes = shot(f"drawer_longpress_{label}") if done == 0 else dump()[0]
        star = find(nodes, rid="appFavorite")
        if star:
            tap(star)
            done += 1
        else:
            print("no favourite button for", label, flush=True)
            close = find(nodes, rid="appMenuClose")
            if close:
                tap(close)
    shot("drawer_after_favourites")

    # --- Launch an app by tapping it, then come back
    nodes, _raw = dump()
    n = find(nodes, text="Settings", rid="appTitle") or find(nodes, text="Ajustes", rid="appTitle") or find(nodes, rid="appTitle")
    if n:
        tap(n)
        time.sleep(2)
        shot("after_tap_app")
    home()
    shot("home_with_favourites")

    # --- Close the drawer by swiping right
    swipe(int(W * 0.85), int(H * 0.55), int(W * 0.15), int(H * 0.55))
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1)
    shot("drawer_before_close")
    swipe(int(W * 0.15), int(H * 0.5), int(W * 0.85), int(H * 0.5))
    shot("after_swipe_right_close")
    home()

    # --- Long press on empty space: the home menu
    long_press(EMPTY)
    nodes = shot("home_menu")

    # --- Add a widget
    if tap_any(nodes, "Añadir widget", "Add widget"):
        time.sleep(2)
        nodes = shot("widget_picker")
        swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.35), 300)
        shot("widget_picker_scrolled")
        swipe(W // 2, int(H * 0.35), W // 2, int(H * 0.7), 300)
        nodes, _raw = dump()
        rows = [n for n in nodes if "TextView" in n.get("class", "") and n.get("text")]
        target = None
        for want in sys.argv[2:] or ["Agenda", "Schedule", "Month", "Mes", "Digital", "Clock"]:
            target = next((n for n in rows if want.lower() in n["text"].lower() and n["box"][1] > H * 0.12), None)
            if target:
                break
        if target is None and len(rows) > 2:
            target = rows[2]
        if target is not None:
            print("picking widget:", target["text"], flush=True)
            tap(target)
            time.sleep(2)
            answer_dialogs("widget")
            time.sleep(2)
            shot("after_widget_pick")
            home()
            time.sleep(2)
            nodes = shot("home_with_widget")

    # --- Favourite long-press menu on home
    nodes, _raw = dump()
    fav = next((n for n in nodes if "TextView" in n.get("class", "") and n["box"][1] > H * 0.55 and n.get("text")
                and n.get("resource-id", "") == ""), None)
    if fav:
        long_press(fav)
        shot("home_favourite_menu")
        sh("input keyevent KEYCODE_BACK")
        time.sleep(1)
        tap(fav)
        time.sleep(2)
        shot("after_tap_favourite")
        home()

    # --- Other gestures
    swipe(W // 2, int(H * 0.75), W // 2, int(H * 0.3))
    shot("after_swipe_up")
    home()
    swipe(int(W * 0.15), int(H * 0.5), int(W * 0.85), int(H * 0.5))
    shot("after_swipe_right")
    home()

    # --- Wallpaper chooser and personalise
    long_press(EMPTY)
    nodes, _raw = dump()
    if tap_any(nodes, "Fondo de pantalla", "Wallpaper"):
        time.sleep(3)
        shot("wallpaper_chooser")
        swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.3), 400)
        time.sleep(1)
        shot("wallpaper_chooser_scrolled")
        sh("input keyevent KEYCODE_BACK")
        time.sleep(1)
    # Every design in turn, as the home screen shows it
    for i in range(8):
        home()
        long_press(EMPTY)
        nodes, _raw = dump()
        if not tap_any(nodes, "Fondo de pantalla", "Wallpaper"):
            print("no wallpaper entry", flush=True)
            break
        time.sleep(2)
        cell = None
        for _ in range(4):
            nodes, _raw = dump()
            cells = [n for n in nodes if n.get("content-desc", "").startswith(("Fondo ", "Wallpaper "))]
            names = sorted({n["content-desc"] for n in cells})
            seen = globals().setdefault("SEEN", [])
            cell = next((n for n in cells if n["content-desc"] not in seen and n["box"][3] < H * 0.9), None)
            if cell:
                break
            swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.4), 400)
        if not cell:
            print("no more designs", flush=True)
            sh("input keyevent KEYCODE_BACK")
            break
        globals()["SEEN"].append(cell["content-desc"])
        tap(cell)
        time.sleep(5)
        home()
        time.sleep(1.5)
        shot("wallpaper_" + cell["content-desc"].split(" ", 1)[1])
    home()
    long_press(EMPTY)
    nodes, _raw = dump()
    if tap_any(nodes, "Personalizar inicio", "Personalizar", "Personalize home", "Personalize"):
        time.sleep(1.5)
        shot("personalize")
        swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.35), 300)
        shot("personalize_scrolled")
        sh("input keyevent KEYCODE_BACK")
    home()
    long_press(EMPTY)
    nodes, _raw = dump()
    if tap_any(nodes, "Ajustes", "Settings"):
        time.sleep(2)
        shot("settings")
        swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.3), 300)
        shot("settings_scrolled")
    home()
    shot("home_final")

    log = adb("logcat", "-d", "-v", "time", timeout=120).stdout.decode(errors="replace")
    pid = sh(f"pidof {PKG}").strip()
    keep = [l for l in log.splitlines()
            if "AndroidRuntime" in l or "System.err" in l or "olauncher" in l.lower() or (pid and f"({pid:>5})" in l)
            or "AppWidget" in l]
    open(f"{OUT}/logcat.txt", "w").write("\n".join(keep[-3000:]))
    print("logcat lines kept:", len(keep), flush=True)


if __name__ == "__main__":
    main()
