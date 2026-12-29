#!/usr/bin/env python3
"""Drives the launcher on the CI emulator with adb, checks what it does and saves a
screenshot of every step.

Each step saves NN_name.png and NN_name.xml (the UI tree) into the output directory.
Every check prints PASS or FAIL; the totals are the last lines of the output. Logcat of
the app goes to logcat.txt, so a crash or a caught exception is visible afterwards.

UITEST_PART says which part to run, so that CI can run them all at once on an emulator each:
one of PARTS, or "wallpapers-1of3" for a share of the designs. Each part starts from a fresh
install and prepares what it needs. Without it, all of it runs in one go.
"""
import os
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET

PKG = "app.olauncher.personal"
# The test-only widget app in .github/uitest/probewidget: it draws like Google Calendar signed in
PROBE = "app.olauncher.probewidget"
OUT = sys.argv[1] if len(sys.argv) > 1 else "shots"
step_no = 0
W, H = 1080, 2400
EMPTY = (900, 1400)
DENSITY = 2.625
RESULTS = []
PART = os.environ.get("UITEST_PART", "all")
DESIGNS = 43


def adb(*args, check=False, timeout=60):
    return subprocess.run(["adb", *args], capture_output=True, timeout=timeout, check=check)


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout).stdout.decode(errors="replace")


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok)))
    print(f"{'PASS' if ok else 'FAIL'}  {name}  {detail}", flush=True)
    return bool(ok)


def dump():
    """The current UI tree as a list of nodes (dicts of attributes; 'box' = l,t,r,b; 'anc' = ids above)."""
    for _ in range(3):
        # Without the rm a failed dump would hand back the tree of an earlier screen
        out = sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        raw = adb("exec-out", "cat", "/sdcard/ui.xml").stdout
        if not raw.strip().startswith(b"<"):
            print("dump failed:", out.strip()[:120], flush=True)
            time.sleep(1.5)
            continue
        try:
            root = ET.fromstring(raw)
        except ET.ParseError:
            time.sleep(1)
            continue
        nodes = []

        def walk(el, anc):
            for n in el.findall("node"):
                a = dict(n.attrib)
                m = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", a.get("bounds", ""))
                a["box"] = tuple(map(int, m.groups())) if m else (0, 0, 0, 0)
                a["anc"] = anc
                # An app installed in the last hour is marked new ("Gmail ✦"), and on a fresh
                # emulator every app is: the tests look for the name alone
                if a.get("text", "").endswith(" ✦") and a.get("resource-id", "").endswith("/appTitle"):
                    a["text"] = a["text"][:-2]
                nodes.append(a)
                rid = a.get("resource-id", "").split("/")[-1]
                walk(n, anc + [rid] if rid else anc)

        walk(root, [])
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


def long_press(n_or_xy, ms=1000):
    x, y = center(n_or_xy) if isinstance(n_or_xy, dict) else n_or_xy
    sh(f"input swipe {x} {y} {x} {y} {ms}")
    time.sleep(1.5)


def swipe(x1, y1, x2, y2, ms=180, rest=1.8):
    sh(f"input swipe {x1} {y1} {x2} {y2} {ms}")
    time.sleep(rest)


def tap_text(nodes, *labels):
    """Taps the first node whose text matches one of the labels. True if one was found."""
    for label in labels:
        n = find(nodes, text=label)
        if n:
            tap(n)
            return True
    return False


def back():
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1)


def home():
    """Back to this launcher. Some screens of other apps (a Google sign-in on a fresh
    emulator) come up late, after the home key: then press it again, and back if needed."""
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    for attempt in range(3):
        top = focus()
        if top == PKG or top is None:
            return
        print(f"home: {top} still on top, pressing again", flush=True)
        if attempt:
            sh("input keyevent KEYCODE_BACK")
            time.sleep(1)
        sh("input keyevent KEYCODE_HOME")
        time.sleep(2)


def focus():
    """Package of the activity on top (the resumed one); the focused window as a fallback.

    mCurrentFocus alone was misleading: the Pixel Launcher keeps a window around for
    recents, and it sometimes showed up there while this launcher was plainly on screen."""
    out = sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'")
    m = re.search(r"ActivityRecord\{\S+ \S+ ([\w.]+)/", out)
    if m:
        return m.group(1)
    out = sh("dumpsys window | grep -E 'mCurrentFocus'")
    m = re.search(r"\s([\w.]+)/", out)
    return m.group(1) if m else out.strip()


def finish_widget_setup():
    """On a widget's own set-up screen, pick the first choice or press its done button."""
    for _ in range(3):
        if focus() == PKG:
            return True
        nodes, _raw = dump()
        done = next((n for n in nodes if (n.get("text", "") + n.get("content-desc", "")).strip().lower() in
                     ("done", "listo", "save", "guardar", "ok", "aceptar", "add", "añadir", "add widget")), None)
        if done is None:
            done = next((n for n in nodes if n.get("clickable") == "true" and n.get("content-desc")
                         and H * 0.15 < n["box"][1] < H * 0.9), None)
        if done is None:
            break
        tap(done)
        time.sleep(2.5)
    return focus() == PKG


def keyboard_shown():
    return "mInputShown=true" in sh("dumpsys input_method | grep mInputShown")


def keyboard_top():
    """Where the keyboard starts, with any notice of its own above the keys; None when it is not known."""
    tops = [int(t) for t in re.findall(r"type=ime\b[^\n]*?frame=\[\d+, ?(\d+)\]\[\d+, ?\d+\][^\n]*?visible=true",
                                       sh("dumpsys window | grep 'type=ime'"))]
    tops = [t for t in tops if t > 0]
    return min(tops) if tops else None


def check_above_keyboard(name, nodes):
    """The keyboard can grow (suggestions, a notice of its own): it must not cover the button."""
    button, top = find(nodes, text="Guardar"), keyboard_top()
    if top is None:
        print(f"NOTE  {name}: the keyboard's place is not known", flush=True)
    check(f"{name}: Guardar stays above the keyboard", button and (top is None or button["box"][3] <= top),
          f"{button and button['box']} keyboard from {top}")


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
                tap_text(nodes, "Allow", "Permitir", "Create", "Crear", "OK")
            time.sleep(1.5)
        else:
            return


def stable_dump():
    """A dump taken once the screen has stopped moving (two in a row with the same boxes)."""
    nodes, raw = dump()
    for _ in range(4):
        time.sleep(0.4)
        again, raw2 = dump()
        if [n["box"] for n in again] == [n["box"] for n in nodes]:
            return again, raw2
        nodes, raw = again, raw2
    return nodes, raw


def personalize(*taps):
    """Opens Personalize, taps the rows with these labels in turn, returns the values shown after."""
    if not home_menu("Ajustes", "Settings"):
        return None
    time.sleep(1.5)
    for label in taps:
        row = find_in_personalize(label)
        if row:
            tap(row)
            time.sleep(0.8)
    nodes, _raw = dump()
    values = [n.get("text", "") for n in nodes if n.get("text")]
    back()
    time.sleep(1)
    return values


def sheet_span(nodes):
    """Top and bottom of what scrolls in the sheet: its title and sections stay above, Cerrar below."""
    scroll = next((n for n in nodes if n.get("class") == "android.widget.ScrollView"), None)
    return (scroll["box"][1], scroll["box"][3]) if scroll else (int(H * 0.1), int(H * 0.88))


def in_sheet(nodes, label):
    """The row with this label, when it is wholly in view (the sections on top repeat some names)."""
    top, bottom = sheet_span(nodes)
    return next((n for n in nodes if n.get("text") == label and n["box"][1] >= top and n["box"][3] <= bottom - 6
                 and n["box"][3] - n["box"][1] > 20), None)


def find_in_personalize(label):
    """The Settings row with this label, scrolling the sheet to it: down from where it is, then again from the top."""
    for step in (0.55, 0.3):
        before = None
        for _ in range(20):
            nodes, _raw = stable_dump()
            row = in_sheet(nodes, label)
            if row:
                return row
            top, bottom = sheet_span(nodes)
            now = [(n["text"], n["box"]) for n in nodes if n.get("text") and n["box"][1] >= top]
            if now == before:
                break
            before = now
            span = bottom - top
            swipe(W // 2, top + int(span * 0.85), W // 2, top + int(span * (0.85 - step)), 600, rest=0.4)
        # Back to the top. Not a short flick: adb waits for the app to take in the finger going down,
        # and if that uses up the whole swipe it sends no movement at all, only a tap on that row
        before = None
        for _ in range(10):
            swipe(W // 2, top + int((bottom - top) * 0.15), W // 2, top + int((bottom - top) * 0.9), 450, rest=0.6)
            nodes, _raw = dump()
            now = [(n["text"], n["box"]) for n in nodes if n.get("text")]
            if now == before:
                break
            before = now
    return None


def undo_time(ms):
    """How long Android tells apps to leave what can be tapped on screen (0 for as designed). Reading the
    screen takes a couple of seconds, so the undo bar is given longer while it is being tested."""
    sh(f"settings put secure accessibility_interactive_ui_timeout_ms {ms}")
    time.sleep(1)


def pixel(png, x, y):
    from PIL import Image
    return Image.open(png).convert("RGB").getpixel((int(x), int(y)))


def last_shot(name):
    return f"{OUT}/{step_no:02d}_{name}.png"


def go_home():
    home()
    nodes, _raw = dump()
    return nodes


def four_favourites():
    """Home with four favourites and nothing else, for the parts that start there."""
    have = len(favourites(go_home()))
    for label in ("Calendar", "Chrome", "Cámara", "Contactos", "Reloj", "Maps"):
        if have >= 4:
            break
        have += add_favourites(label)
    check("ready: four favourites on home", len(favourites(go_home())) == 4)


def agenda_on():
    made = make_calendar_events()
    if row_value_list(personalize("Agenda en inicio") or [], "Agenda en inicio") == "No":
        personalize("Agenda en inicio")
    answer_dialogs("agenda_ready")
    home()
    return made


def open_some_apps():
    """So that there are recent and most used apps."""
    for label in ("Reloj", "Contactos", "Reloj"):
        n = drawer_to(label)
        if n:
            tap(n)
            time.sleep(2)
    home()


def drawer_starting(label):
    """As drawer_to, for a name that may carry the minutes left after it."""
    home()
    nodes = open_drawer()
    for _ in range(12):
        n = next((x for x in nodes if x.get("resource-id", "").endswith("/appTitle")
                  and x.get("text", "").startswith(label)), None)
        if n:
            return n
        drawer_scroll(nodes)
        nodes, _raw = dump()
    return None


def personalize_open(label):
    """Opens Personalize and taps one row, leaving what it opens on screen. True when tapped."""
    if not home_menu("Ajustes", "Settings"):
        return False
    time.sleep(1.5)
    row = find_in_personalize(label)
    if not row:
        back()
        return False
    tap(row)
    time.sleep(1.5)
    return True


def icon_change(before_png, after_png, box):
    """How much the start of a favourite's row changed between two screenshots (0-255 mean),
    where its icon appears: a square as tall as the row, at its left edge."""
    from PIL import Image, ImageChops, ImageStat
    l, t, r, b = box
    area = (l, t, l + (b - t), b)
    a = Image.open(before_png).convert("RGB").crop(area)
    c = Image.open(after_png).convert("RGB").crop(area)
    return sum(ImageStat.Stat(ImageChops.difference(a, c)).mean) / 3


def icon_saturation(png, box):
    """Mean colour saturation (0-255) of the icon at the start of a favourite's row.

    Only the middle of the icon is measured (it is about half as wide as the row is high, and starts at the
    row's edge), so a colourful wallpaper around it does not count.
    """
    from PIL import Image, ImageStat
    l, t, r, b = box
    high = b - t
    cx, cy, half = l + high * 0.24, (t + b) / 2, high * 0.15
    area = tuple(round(v) for v in (cx - half, cy - half, cx + half, cy + half))
    return ImageStat.Stat(Image.open(png).convert("RGB").crop(area).convert("HSV")).mean[1]


def close_personalize():
    """Back out of Personalize (and the keyboard) to the bare home screen."""
    for _ in range(3):
        nodes, _raw = dump()
        if not (find(nodes, text="Apariencia") or find(nodes, text="Sistema y lanzador") or keyboard_shown()):
            break
        back()
    home()


def starts_of(package):
    """How many times this launcher has started an activity of that package (from the system log).

    The package on top afterwards is not the same thing: Drive without an account hands over to
    the Google sign-in screen at once, so the top is com.google.android.gms."""
    out = sh(f"logcat -d -s ActivityTaskManager:I | grep 'START u0' | grep 'cmp={package}/' "
             f"| grep -c '({PKG}'")
    try:
        return int(out.strip().splitlines()[-1])
    except (ValueError, IndexError):
        return 0


def calendar_views_sent():
    """How many times this launcher has asked Calendar to show an event (from the system log)."""
    out = sh("logcat -d -s ActivityTaskManager:I | grep 'act=android.intent.action.VIEW dat=content://com.android.calendar' "
             f"| grep -c '({PKG}'")
    try:
        return int(out.strip().splitlines()[-1])
    except (ValueError, IndexError):
        return 0


def calendar_row(nodes, name):
    return next((n for n in nodes if n.get("content-desc") == name and n.get("checkable") == "true"), None)


def row_value(nodes, label):
    """The value shown right of a Personalize row's label."""
    for i, n in enumerate(nodes):
        if n.get("text") == label:
            return next((m.get("text") for m in nodes[i + 1:i + 4] if m.get("text")), None)
    return None


def row_value_list(values, label):
    """The value after a label in a flat list of texts."""
    return values[values.index(label) + 1] if label in values and values.index(label) + 1 < len(values) else None


def set_night_mode_off():
    """Night mode follows the clock, and the emulator's clock may well be in the night:
    switch it off so every run sees the daytime home screen. True when it reads No."""
    label = "Modo noche (23:00 – 7:00)"
    if not home_menu("Ajustes", "Settings"):
        return False
    time.sleep(1.5)
    nodes, _raw = stable_dump()
    shot("personalize_first")
    for _ in range(2):
        if row_value(nodes, label) != "Sí":
            break
        tap_text(nodes, label)
        time.sleep(0.8)
        nodes, _raw = stable_dump()
    value = row_value(nodes, label)
    print("night mode:", value, flush=True)
    back()
    time.sleep(1)
    return value == "No"


def touch(action, x, y):
    sh(f"input motionevent {action} {int(x)} {int(y)}")


def hold_and_drag(x1, y1, x2, y2, hold=1.3, steps=8, shot_name=None):
    """Press, hold until the long press counts, move in steps, let go."""
    touch("DOWN", x1, y1)
    time.sleep(hold)
    for i in range(1, steps + 1):
        touch("MOVE", x1 + (x2 - x1) * i / steps, y1 + (y2 - y1) * i / steps)
        time.sleep(0.05)
    time.sleep(0.4)
    if shot_name:
        open(f"{OUT}/{shot_name}.png", "wb").write(adb("exec-out", "screencap", "-p").stdout)
    touch("UP", x2, y2)
    time.sleep(1.5)


def make_calendar_events():
    """A local calendar with three events in the week ahead. Returns when the first one
    starts (ms), or 0 when the provider says no."""
    sh(f"pm grant {PKG} android.permission.READ_CALENDAR")
    acct = "caller_is_syncadapter=true&account_name=prueba&account_type=LOCAL"
    sh(f"content insert --uri 'content://com.android.calendar/calendars?{acct}' "
       "--bind account_name:s:prueba --bind account_type:s:LOCAL --bind name:s:Prueba "
       "--bind calendar_displayName:s:Prueba --bind calendar_color:i:-16743169 "
       "--bind calendar_access_level:i:700 --bind ownerAccount:s:prueba "
       "--bind visible:i:1 --bind sync_events:i:1")
    out = sh("content query --uri content://com.android.calendar/calendars --projection _id:account_name")
    m = re.search(r"_id=(\d+), account_name=prueba", out)
    print("calendar:", out.strip()[:200], flush=True)
    if not m:
        return 0
    cal = m.group(1)
    now = int(sh("date +%s").strip() or "0") * 1000
    hour = 3600 * 1000
    for title, start in [("Reunion de equipo", now + 2 * hour), ("Dentista", now + 26 * hour), ("Cena con amigos", now + 74 * hour)]:
        out = sh(f"content insert --uri content://com.android.calendar/events --bind calendar_id:i:{cal} "
                 f"--bind 'title:s:{title}' --bind dtstart:l:{start} --bind dtend:l:{start + hour} "
                 "--bind eventTimezone:s:UTC")
        if out.strip():
            print("event insert:", out.strip()[:200], flush=True)
    return now + 2 * hour


def titles(nodes):
    """App names on screen in the drawer, top to bottom."""
    return [n["text"] for n in nodes if n.get("resource-id", "").endswith("/appTitle") and n.get("text")]


def title_tops(nodes):
    """Where each app name in the drawer starts, in pixels from the top. Names cut by the top edge are left out."""
    lst = find(nodes, rid="recyclerView")
    edge = lst["box"][1] if lst else 0
    return {n["text"]: n["box"][1] for n in nodes
            if n.get("resource-id", "").endswith("/appTitle") and n.get("text") and n["box"][1] > edge}


def favourites(nodes):
    """Favourite labels on the home screen, top to bottom (the hint of an empty home is not one)."""
    return [n for n in nodes if "homeAppsLayout" in n["anc"] and "TextView" in n.get("class", "") and n.get("text")
            and "todas tus apps" not in n["text"] and n["box"][3] > n["box"][1]]


def widget_headers(nodes):
    """The widgets on home (each is the widget alone, described as "Widget <name> · ...")."""
    return [n for n in nodes if "homeWidgets" in n["anc"] and n.get("content-desc", "").startswith("Widget ")]


def widget_drawn(nodes, name):
    """True once the widget has something to read in it (the card Android puts first has not)."""
    box = next((n["box"] for n in widget_headers(nodes) if n["content-desc"].startswith(f"Widget {name}")), None)
    return bool(box) and any("homeWidgets" in n["anc"] and n.get("text") and box[1] <= n["box"][1] < box[3] for n in nodes)


def tap_widget(name, when="on its own"):
    """Taps the top of that widget: its app must open."""
    box = next((n["box"] for n in widget_headers(dump()[0]) if n["content-desc"].startswith(f"Widget {name}")), None)
    if box:
        tap(((box[0] + box[2]) // 2, box[1] + max(30, (box[3] - box[1]) // 12)))
        time.sleep(4)
    shot("widget_tapped")
    check(f"widgets: a tap on the widget opens its app, {when}", box and focus() != PKG, focus())


def widget_titles(nodes):
    """Widget names in the order they are on the home screen."""
    return [n["content-desc"][len("Widget "):].split(" · ")[0] for n in widget_headers(nodes)]


def empty_spot():
    """A point on the home screen with nothing under it: right of the favourite names."""
    nodes, _raw = dump()
    scroll = find(nodes, rid="homeAppsScroll")
    if scroll and scroll["box"][3] - scroll["box"][1] > 200:
        l, t, r, b = scroll["box"]
        return int(W * 0.88), t + int((b - t) * 0.4)
    return EMPTY


def open_drawer():
    swipe(int(W * 0.85), int(H * 0.5), int(W * 0.15), int(H * 0.5))
    nodes, _raw = dump()
    return nodes


def drawer_to(label):
    """Scrolls the open drawer until the app is on screen; returns its node."""
    seen_first = None
    # Back to the top by opening the list again: pulling down at the top would close it
    home()
    open_drawer()
    for _ in range(12):
        nodes, _raw = dump()
        top, bottom = drawer_list_span(nodes)
        n = find(nodes, text=label, rid="appTitle")
        if n and n["box"][3] <= bottom:
            return n
        t = titles(nodes)
        if t and t == seen_first:
            return n
        seen_first = t
        drawer_scroll(nodes)
    return None


def drawer_list_span(nodes):
    """Top and bottom of the app list on screen. With the keyboard set to come up on its own, half the screen is keyboard."""
    lst = find(nodes, rid="recyclerView")
    if lst and lst["box"][3] - lst["box"][1] > 300:
        return lst["box"][1], lst["box"][3]
    return int(H * 0.3), int(H * 0.86)


def drawer_scroll(nodes):
    """One page down, swiping inside the list itself."""
    top, bottom = drawer_list_span(nodes)
    span = bottom - top
    swipe(W // 2, top + int(span * 0.8), W // 2, top + int(span * 0.25), 500)


def home_menu(*labels):
    """Long press on empty space, then one of the labels. True when the entry was there."""
    for attempt in range(3):
        home()
        long_press(empty_spot())
        nodes, _raw = dump()
        # Only in the menu itself: home has a favourite called "Ajustes" too (the phone's settings)
        in_menu = find(nodes, text="Añadir widget") or find(nodes, text="Add widget")
        if in_menu and tap_text(nodes, *labels):
            return True
        shot(f"home_menu_missing_{attempt}")
        back()
    return False


def add_widget(wants):
    if not home_menu("Añadir widget", "Add widget"):
        return None
    time.sleep(2)
    target = None
    for _ in range(14):
        nodes, _raw = dump()
        rows = [n for n in nodes if "TextView" in n.get("class", "") and n.get("text")]
        for want in wants:
            # The exact widget name first: "Digital" is also part of the app name "Bienestar digital"
            target = next((n for n in rows if want.lower() == n["text"].lower() and H * 0.12 < n["box"][1] < H * 0.88), None) \
                or next((n for n in rows if n["text"].lower().startswith(want.lower()) and H * 0.12 < n["box"][1] < H * 0.88), None)
            if target:
                break
        if target:
            break
        swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.4), 400)
        # Let the fling settle, or the tap lands on a row that has moved on since the dump
        time.sleep(1.5)
    if target is None:
        back()
        return None
    name = target["text"]
    print("picking widget:", name, flush=True)
    tap(target)
    time.sleep(2)
    answer_dialogs("widget")
    time.sleep(2)
    return name


def unstop_probe():
    """A package never opened is "stopped" and Android masks its widgets: open it once."""
    sh(f"am start -n {PROBE}/.ProbeActivity")
    time.sleep(2)


def probe_on_home(nodes):
    """The probe widget on home: (drawn in full, the error shown in its place if any)."""
    drawn = bool(find(nodes, text="Probe OK") and find(nodes, text="Probe row 1"))
    error = find(nodes, contains="Couldn't add widget") or find(nodes, contains="No se ha podido añadir el widget") \
        or find(nodes, contains="dibujar este widget")
    return drawn, error


def probe_before():
    """With the build before this one installed: how it shows the probe widget. Only printed,
    as the "before" of the fix; the checks are in main(), on this build."""
    global W, H, EMPTY
    m = re.search(r"(\d+)x(\d+)", sh("wm size"))
    if m:
        W, H = int(m.group(1)), int(m.group(2))
    EMPTY = (int(W * 0.88), int(H * 0.62))
    sh(f"cmd locale set-app-locales {PKG} --locales es-ES")
    unstop_probe()
    for _ in range(8):
        if "Success" in sh(f"cmd package set-home-activity {PKG}/app.olauncher.MainActivity"):
            break
        time.sleep(5)
    home()
    time.sleep(3)
    answer_dialogs("before_first")
    name = add_widget(["Probe widget"])
    home()
    time.sleep(3)
    nodes = shot("before_probe_widget")
    drawn, error = probe_on_home(nodes)
    print(f"BEFORE: probe widget {name!r}: drawn={drawn} error={error and (error.get('text') or error.get('content-desc'))!r}",
          flush=True)
    log = adb("logcat", "-d", "-v", "time", timeout=120).stdout.decode(errors="replace")
    for line in log.splitlines():
        if "Error inflating RemoteViews" in line or "can't use method with RemoteViews" in line:
            print("BEFORE logcat:", line, flush=True)


def add_favourites(*labels):
    """Puts the apps on home from the app list. Returns how many went on."""
    added = 0
    for label in labels:
        n = drawer_to(label)
        if not n:
            continue
        long_press(n)
        nodes, _raw = dump()
        if tap_text(nodes, "Añadir a la pantalla principal"):
            added += 1
        else:
            back()
    return added


def apply_wallpapers(count, only=None):
    """Applies the first [count] designs from the chooser (of [only] when given), one by one, with a
    screenshot of home on each. Returns their names."""
    seen = []
    for i in range(count):
        if not home_menu("Fondo de pantalla", "Wallpaper"):
            print("no wallpaper entry", flush=True)
            break
        time.sleep(2)
        cell = None
        for _ in range(30):
            nodes, _raw = dump()
            cells = [n for n in nodes if n.get("content-desc", "").startswith(("Fondo ", "Wallpaper "))]
            # The last row ends near the bottom of the sheet: enough of it in view to tap is enough
            cell = next((n for n in cells if n["content-desc"] not in seen and (only is None or n["content-desc"] in only)
                         and n["box"][3] - n["box"][1] > 150 and n["box"][1] < H * 0.8), None)
            if cell:
                break
            swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.45), 500)
        if not cell:
            back()
            break
        seen.append(cell["content-desc"])
        tap((center(cell)[0], (cell["box"][1] + min(cell["box"][3], int(H * 0.9))) // 2))
        time.sleep(6)
        home()
        time.sleep(1.5)
        shot("wallpaper_" + cell["content-desc"].split(" ", 1)[1])
    return seen


def wallpaper_names():
    """Every design in the chooser, in order."""
    names = []
    if not home_menu("Fondo de pantalla", "Wallpaper"):
        return names
    time.sleep(2)
    still = 0
    for _ in range(40):
        nodes, _raw = dump()
        new = [n["content-desc"] for n in nodes if n.get("content-desc", "").startswith(("Fondo ", "Wallpaper "))
               and n["content-desc"] not in names]
        names += new
        still = 0 if new else still + 1
        if still == 2:
            break
        swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.4), 500, rest=1)
    home()
    return names


def wallpapers_only(share, shares):
    """One share of the designs, on a home with apps on it, to see how the names read on each."""
    names = ("Calendar", "Chrome", "Cámara", "Contactos", "Ajustes", "Archivos", "Fotos",
             "Gmail", "Google", "Maps", "Mensajes", "Reloj", "Teléfono", "YouTube")
    added = add_favourites(*names)
    home()
    check("wallpaper: home has apps on it to read against the designs", added >= 10, str(added))
    every = wallpaper_names()
    check(f"wallpaper: the chooser has all {DESIGNS} designs", len(every) == DESIGNS, f"{len(every)}: {every}")
    mine = every[share - 1::shares]
    seen = apply_wallpapers(len(mine), mine)
    check(f"wallpaper: every design of share {share} of {shares} can be applied", mine and sorted(seen) == sorted(mine),
          f"{len(seen)} of {len(mine)}, missing {sorted(set(mine) - set(seen))}")


def finish():
    """Looks for crashes in the system log, saves it and prints the totals."""
    log = adb("logcat", "-d", "-v", "time", timeout=120).stdout.decode(errors="replace")
    pid = sh(f"pidof {PKG}").strip()
    keep = [l for l in log.splitlines()
            if "AndroidRuntime" in l or "System.err" in l or "olauncher" in l.lower() or (pid and f"({pid:>5})" in l)
            or "AppWidget" in l]
    open(f"{OUT}/logcat.txt", "w").write("\n".join(keep[-4000:]))
    print("logcat lines kept:", len(keep), flush=True)
    # Every crash, of any process, keeps its whole stack in crashes.txt (logcat.txt only keeps
    # the last lines). A crash of another app (Google services on an emulator without an
    # account, say) is reported but only a crash of the launcher fails the run.
    lines = log.splitlines()
    blocks = []
    for i, l in enumerate(lines):
        if "FATAL EXCEPTION" in l:
            pid_tag = l[l.find("("):l.find(")") + 1]
            block = [x for x in lines[i:i + 80] if pid_tag in x and "AndroidRuntime" in x]
            # A crash told under another tag has no stack here: its first line still counts
            blocks.append(block or [l])
    open(f"{OUT}/crashes.txt", "w").write("\n\n".join("\n".join(b) for b in blocks))
    ours = [b for b in blocks if any(f"Process: {PKG}," in x or ("FATAL EXCEPTION" in x and PKG in x) for x in b)]
    others = [b for b in blocks if b not in ours]
    for b in others:
        proc = next((x.split("Process: ", 1)[1] for x in b if "Process: " in x), "?")
        print("NOTE  another app crashed (not the launcher):", b[0][:18], proc, flush=True)
    stray = [l for l in lines if "AndroidRuntime" in l and PKG in l and "Process: " not in l]
    check("no crash in the whole run", not ours and not stray, str([b[:4] for b in ours[:2]] + stray[:2]))
    check("the launcher is still running", bool(pid))

    failed = [n for n, ok in RESULTS if not ok]
    print(f"\nCHECKS: {len(RESULTS) - len(failed)} passed, {len(failed)} failed", flush=True)
    for n in failed:
        print("  FAILED:", n, flush=True)


def set_up():
    """A fresh phone: tried out first from another launcher, then made the default one."""
    global W, H, EMPTY
    m = re.search(r"(\d+)x(\d+)", sh("wm size"))
    if m:
        W, H = int(m.group(1)), int(m.group(2))
    print("screen", W, H, flush=True)
    EMPTY = (int(W * 0.88), int(H * 0.62))

    # A phone set up the way this launcher is meant for: dark, in Spanish, soft keyboard available
    sh("cmd uimode night yes")
    sh("settings put secure show_ime_with_hard_keyboard 1")
    sh(f"cmd locale set-app-locales {PKG} --locales es-ES")
    # Opened from another launcher, as when trying it out before making it the default one
    sh(f"am start -n {PKG}/app.olauncher.MainActivity")
    time.sleep(5)
    answer_dialogs("first")
    nodes, _raw = dump()
    if find(nodes, contains="default home app"):
        shot("default_launcher_question")
        tap_text(nodes, "Cancel", "Cancelar")
    nodes = shot("opened_from_another_launcher")
    check("not default: no permission is asked for while trying it out", not find(nodes, contains="calendar"))
    note = find(nodes, rid="setDefaultLauncher")
    hint = find(nodes, contains="Deslizar a la izquierda")
    check("not default: the note to make it the default launcher is shown", note)
    check("not default: the note covers nothing", note and hint and note["box"][1] >= hint["box"][3],
          f"{note and note['box']} {hint and hint['box']}")
    nodes = open_drawer()
    if not find(nodes, rid="recyclerView"):
        # Just started: the first swipe can come before the screen is ready for it
        shot("not_default_first_swipe")
        time.sleep(2)
        nodes = open_drawer()
    check("not default: the app list opens with a swipe to the left", find(nodes, rid="recyclerView"))
    back()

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
        back()
        home()
        answer_dialogs("first")
    check("setup: night mode off for the run", set_night_mode_off())
    home()
    nodes = shot("home_first")
    check("home: clock on screen", find(nodes, rid="clock"))
    check("home: empty favourites explain themselves", find(nodes, contains="Deslizar a la izquierda"))
    check("home: no first-run tips over the screen", not find(nodes, rid="firstRunTips"))


def app_list():
    """The list of every app: scrolling, letters, search, its menus."""
    nodes = go_home()
    # ------------------------------------------------------------ the app list
    nodes = open_drawer()
    nodes = shot("drawer_open")
    check("drawer: opens with a swipe to the left", find(nodes, rid="recyclerView"))
    check("drawer: keyboard stays down until asked for", not keyboard_shown())
    first = titles(nodes)
    check("drawer: shows a full screen of apps", len(first) >= 9, str(len(first)))
    title = find(nodes, rid="drawerTitle")
    check("drawer: fills the screen by default", title and title["box"][1] < H * 0.08, str(title and title["box"]))

    swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.3), 300)
    nodes = shot("drawer_scrolled")
    check("drawer: list scrolls up", titles(nodes)[:1] != first[:1], f"{first[:1]} -> {titles(nodes)[:1]}")
    for _ in range(3):
        nodes, _raw = dump()
        if titles(nodes)[:1] == first[:1]:
            break
        swipe(W // 2, int(H * 0.4), W // 2, int(H * 0.8), 300)
    nodes, _raw = dump()
    check("drawer: list scrolls back down", titles(nodes)[:1] == first[:1])
    title_top = find(nodes, rid="drawerTitle")
    title_top = title_top["box"][1] if title_top else 0

    # At the top, the panel follows the finger: a short pull springs back, a long one closes it
    swipe(W // 2, int(H * 0.42), W // 2, int(H * 0.5), 700)
    nodes = shot("drawer_short_pull")
    title = find(nodes, rid="drawerTitle")
    check("drawer: a short pull at the top springs back", find(nodes, rid="recyclerView") and title
          and abs(title["box"][1] - title_top) < 12, f"{title_top} -> {title and title['box']}")
    proc = subprocess.Popen(["adb", "shell", f"input swipe {W // 2} {int(H * 0.4)} {W // 2} {int(H * 0.92)} 2400"])
    time.sleep(1.6)
    open(f"{OUT}/drawer_pulled_down.png", "wb").write(adb("exec-out", "screencap", "-p").stdout)
    proc.wait(timeout=30)
    time.sleep(1.5)
    nodes = shot("drawer_after_long_pull")
    check("drawer: a long pull down at the top closes it", find(nodes, rid="clock") and not find(nodes, rid="recyclerView"))
    check("drawer: that pull opens nothing", focus() == PKG, focus())
    nodes = open_drawer()

    # Letter index: drag down it, with a picture while the finger is on it
    index = find(nodes, rid="letterIndex")
    if check("drawer: letter index is there", index):
        l, t, r, b = index["box"]
        x = (l + r) // 2
        mid = (t + b) // 2
        proc = subprocess.Popen(["adb", "shell", f"input swipe {x} {mid - 200} {x} {mid + 260} 3500"])
        time.sleep(2.2)
        open(f"{OUT}/letter_index_touch.png", "wb").write(adb("exec-out", "screencap", "-p").stdout)
        proc.wait(timeout=30)
        time.sleep(1.5)
        nodes = shot("drawer_after_letter_index")
        check("drawer: letter index jumps through the list", titles(nodes)[:1] != first[:1],
              f"{first[:1]} -> {titles(nodes)[:1]}")

    # Search: tap it, type, the list narrows; a single match opens by itself
    nodes, _raw = dump()
    search = find(nodes, rid="search_src_text") or find(nodes, rid="search")
    if check("drawer: search field is there", search):
        tap(search)
        time.sleep(1.5)
        check("drawer: tapping the search brings the keyboard", keyboard_shown())
        sh("input text ca")
        time.sleep(1.5)
        nodes = shot("drawer_search_ca")
        found = titles(nodes)
        check("drawer: typing narrows the list", 0 < len(found) <= 4 and all("ca" in t.lower().replace("á", "a") for t in found), str(found))
        sh("input keyevent KEYCODE_DEL")
        sh("input keyevent KEYCODE_DEL")
        # Best match first: "ma" is how Maps starts, and only somewhere inside Cámara and Gmail
        sh("input text ma")
        time.sleep(1.5)
        nodes = shot("drawer_search_ma")
        found = titles(nodes)
        check("drawer: the name that starts with what was typed comes first", found[:1] == ["Maps"], str(found))
        check("drawer: names that only contain it follow", len(found) >= 2 and all("ma" in t.lower().replace("á", "a") for t in found), str(found))
        sh("input keyevent KEYCODE_DEL")
        sh("input keyevent KEYCODE_DEL")
        sh("input text gma")
        time.sleep(3)
        check("drawer: a single match opens the app", focus() != PKG, focus())
        shot("after_search_launch")
    home()

    # Long-press menu: four favourites
    open_drawer()
    wanted = ["Calendar", "Calendario", "Camera", "Cámara", "Chrome", "Clock", "Reloj", "Contacts", "Contactos"]
    done = 0
    for label in wanted:
        if done >= 4:
            break
        nodes, _raw = dump()
        n = find(nodes, text=label, rid="appTitle")
        if not n:
            continue
        long_press(n)
        nodes = shot(f"drawer_menu_{label}") if done == 0 else dump()[0]
        if done == 0:
            check("drawer: long press opens the app menu", find(nodes, text="Añadir a la pantalla principal"))
            check("drawer: menu has rename, hide, uninstall and info",
                  all(find(nodes, text=t) for t in ("Renombrar", "Ocultar", "Desinstalar", "Información de la app")))
        if tap_text(nodes, "Añadir a la pantalla principal"):
            done += 1
        else:
            back()
    check("drawer: four apps made favourites", done == 4, str(done))

    # A favourite's menu now offers to take it off the home screen
    nodes, _raw = dump()
    n = find(nodes, text="Chrome", rid="appTitle")
    if n:
        long_press(n)
        nodes, _raw = dump()
        check("drawer: a favourite's menu offers to remove it", find(nodes, text="Quitar de la pantalla principal"))
        back()

    # Rename from the menu
    n = drawer_to("Drive")
    if n:
        long_press(n)
        nodes, _raw = dump()
        if tap_text(nodes, "Renombrar"):
            time.sleep(2)
            nodes = shot("drawer_rename_field")
            field = find(nodes, rid="etAppRename")
            if check("drawer: rename opens the field in the row", field):
                sh("input text Nube")
                time.sleep(1)
                nodes, _raw = dump()
                save = find(nodes, rid="tvSaveRename")
                if save:
                    tap(save)
                time.sleep(2)
                if keyboard_shown():
                    back()
                n = drawer_to("Nube")
                shot("drawer_renamed")
                check("drawer: the app shows its new name", n)
                # Its own name still finds it
                nodes, _raw = dump()
                search = find(nodes, rid="search_src_text") or find(nodes, rid="search")
                if search:
                    was = starts_of("com.google.android.apps.docs")
                    tap(search)
                    time.sleep(1)
                    sh("input text driv")
                    time.sleep(3)
                    check("drawer: a renamed app is still found by its own name",
                          starts_of("com.google.android.apps.docs") == was + 1, focus())
                    home()
                    open_drawer()

    # Tap an app: it opens
    n = drawer_to("Ajustes") or drawer_to("Settings")
    if n:
        tap(n)
        time.sleep(2.5)
        check("drawer: tapping an app opens it", focus() != PKG, focus())
        shot("after_tap_app")
    home()
    nodes = shot("home_with_favourites")
    check("home: the four favourites are listed", len(favourites(nodes)) == 4, str([n["text"] for n in favourites(nodes)]))

    # Swipe right closes the drawer
    nodes = open_drawer()
    check("drawer: opens again from home", find(nodes, rid="recyclerView"))
    swipe(int(W * 0.15), int(H * 0.5), int(W * 0.85), int(H * 0.5))
    nodes = shot("after_swipe_right_close")
    check("drawer: a swipe to the right closes it", find(nodes, rid="clock") and not find(nodes, rid="recyclerView"))
    check("drawer: that swipe does not open the app under the finger", focus() == PKG, focus())
    home()
    open_drawer()
    back()
    nodes, _raw = dump()
    check("drawer: the back gesture closes it", find(nodes, rid="clock") and not find(nodes, rid="recyclerView"))
    open_drawer()
    home()
    nodes, _raw = dump()
    check("drawer: the home button returns to the home screen", find(nodes, rid="clock") and not find(nodes, rid="recyclerView"))


def home_favourites():
    """The favourites on home: their menu, order, opening them."""
    nodes = go_home()
    # ------------------------------------------------------------ favourites on home
    nodes, _raw = dump()
    favs = favourites(nodes)
    if favs:
        long_press(favs[0])
        nodes = shot("home_favourite_menu")
        check("home: long press on a favourite opens its menu", find(nodes, text="Quitar de la pantalla principal"))
        check("home: the first favourite can move down", find(nodes, text="Bajar"))
        tap_text(nodes, "Bajar")
        time.sleep(1.5)
        nodes, _raw = dump()
        now = [n["text"] for n in favourites(nodes)]
        check("home: Bajar moves the favourite down", len(now) > 1 and now[1] == favs[0]["text"], str(now))

        # Hold a favourite and drag it two places down
        favs = favourites(nodes)
        if len(favs) >= 3:
            before = [n["text"] for n in favs]
            x1, y1 = center(favs[0])
            x1 = favs[0]["box"][0] + 40
            _x, y2 = center(favs[2])
            hold_and_drag(x1, y1, x1, y2 + 10, shot_name="home_favourite_dragging")
            nodes = shot("home_favourite_dropped")
            now = [n["text"] for n in favourites(nodes)]
            want = before[1:3] + before[:1] + before[3:]
            check("home: a favourite dragged two places down lands there", now == want, f"{before} -> {now}")
            check("home: dragging opens nothing", focus() == PKG, focus())
            nodes, _raw = dump()
        tap(favourites(nodes)[0])
        time.sleep(2.5)
        check("home: tapping a favourite opens it", focus() != PKG, focus())
        shot("after_tap_favourite")
        home()
        time.sleep(1.5)
        # Not only on the word: well past the name, towards the middle of the screen
        nodes, _raw = dump()
        favs = favourites(nodes)
        if favs:
            box = favs[-1]["box"]
            check("home: a favourite reaches past the middle of the screen", box[2] > W * 0.6, str(box))
            tap((int(W * 0.6), (box[1] + box[3]) // 2))
            time.sleep(2.5)
            check("home: a tap beside the name, mid-screen, opens it", focus() != PKG, f"{favs[-1]['text']} -> {focus()}")
            home()
            time.sleep(1.5)


def undo_and_hidden():
    """Putting things back, hidden apps, a favourite whose app is gone, and the app the clock opens."""
    undo_time(20000)
    n = drawer_to("Maps")
    if check("undo: an app to hide is in the list", n):
        long_press(n)
        tap_text(dump()[0], "Ocultar")
        nodes = shot("undo_hide")
        bar = find(nodes, text="Deshacer")
        search = find(nodes, rid="search")
        check("undo: hiding an app says where it went and offers to undo it",
              bar and find(nodes, contains="Maps, oculta. Está en Ajustes") and "Maps" not in titles(nodes))
        check("undo: the bar leaves the search field free", bar and search and bar["box"][3] <= search["box"][1] + 4,
              f"{bar and bar['box']} {search and search['box']}")
        if bar:
            tap(bar)
        time.sleep(1)
        check("undo: the hidden app is back in the list", drawer_to("Maps"))

    favs = favourites(go_home())
    was = [f["text"] for f in favs]
    if check("undo: favourites to take off", len(favs) >= 3, str(was)):
        long_press(favs[1])
        tap_text(dump()[0], "Quitar de la pantalla principal")
        nodes = shot("undo_favourite")
        check("undo: a favourite taken off can be put back", find(nodes, text="Deshacer")
              and was[1] not in [f["text"] for f in favourites(nodes)])
        tap_text(nodes, "Deshacer")
        time.sleep(1)
        nodes, _raw = dump()
        check("undo: it goes back to its place", [f["text"] for f in favourites(nodes)] == was,
              f"{was} -> {[f['text'] for f in favourites(nodes)]}")
        undo_time(0)
        long_press(favourites(nodes)[-1])
        tap_text(dump()[0], "Quitar de la pantalla principal")
        time.sleep(7)
        check("undo: left alone, the bar goes by itself", not find(dump()[0], text="Deshacer"))
        add_favourites(was[-1])
    undo_time(0)

    # Hidden apps from Settings, and back to the same place in the sheet
    n = drawer_to("Maps")
    if n:
        long_press(n)
        tap_text(dump()[0], "Ocultar")
        time.sleep(1)
    if check("hidden: Settings has a row for the hidden apps", personalize_open("Apps ocultas")):
        time.sleep(1)
        nodes = shot("hidden_apps")
        check("hidden: it lists them", titles(nodes) == ["Maps"], str(titles(nodes)))
        back()
        time.sleep(1.5)
        nodes = shot("hidden_apps_back")
        check("hidden: back leads to the same place in Settings", in_sheet(nodes, "Apps ocultas"))
        check("hidden: the row says how many", row_value(nodes, "Apps ocultas") == "1", str(row_value(nodes, "Apps ocultas")))
        row = in_sheet(nodes, "Apps ocultas")
        if row:
            tap(row)
            time.sleep(2)
            n = find(dump()[0], text="Maps", rid="appTitle")
            if n:
                long_press(n)
                tap_text(dump()[0], "Mostrar")
                time.sleep(2.5)
            nodes, _raw = dump()
            check("hidden: with the last one shown, Settings again", row_value(nodes, "Apps ocultas") == "Ninguna",
                  str(row_value(nodes, "Apps ocultas")))
        check("hidden: the app is in the list again", drawer_to("Maps"))

    # A favourite whose app is turned off stays, dimmed, and says so
    if add_favourites("Maps"):
        home()
        sh("pm disable-user --user 0 com.google.android.apps.maps")
        time.sleep(3)
        open_drawer()
        home()
        time.sleep(2)
        nodes = shot("ghost_favourite")
        ghost = find(nodes, contains="Maps, ya no está disponible")
        if check("gone: a favourite whose app is gone stays and says so", ghost):
            tap(ghost)
            nodes = shot("ghost_favourite_menu")
            check("gone: a tap explains it and offers to take it off", find(nodes, contains="Ya no se puede abrir")
                  and find(nodes, text="Quitar de la pantalla principal") and focus() == PKG, focus())
        sh("pm enable com.google.android.apps.maps")
        time.sleep(3)
        home()
        open_drawer()
        home()
        time.sleep(2)
        nodes, _raw = dump()
        check("gone: the app comes back, the favourite is as before", not find(nodes, contains="ya no está disponible")
              and "Maps" in [f["text"] for f in favourites(nodes)], str([f["text"] for f in favourites(nodes)]))
        fav = next((f for f in favourites(nodes) if f["text"] == "Maps"), None)
        if fav:
            long_press(fav)
            tap_text(dump()[0], "Quitar de la pantalla principal")

    # A long press on the clock must not forget the app it opens
    clock = find(go_home(), rid="clock")
    long_press(clock)
    nodes = shot("clock_long_press")
    if check("clock: a long press says what it opens and offers another", find(nodes, contains="El reloj abre")
             and find(nodes, text="Elige una app") and find(nodes, text="Usar la del móvil")):
        tap_text(nodes, "Elige una app")
        time.sleep(1.5)
        nodes = shot("clock_choose_app")
        check("clock: the list to choose from opens", find(nodes, rid="recyclerView"))
        back()
        time.sleep(1)
        long_press(clock)
        check("clock: going back without choosing keeps the app it had", find(dump()[0], contains="El reloj abre"))
        home()
        tap(clock)
        time.sleep(2.5)
        check("clock: and a tap opens it", focus() != PKG, focus())
    home()


def settings_sheet():
    """The sheet itself: its sections on top, Cerrar always at hand, rows big enough to touch."""
    if not check("sheet: opens", home_menu("Ajustes", "Settings")):
        return
    time.sleep(1.5)
    nodes, _raw = stable_dump()
    check("sheet: Cerrar is in view at the top", find(nodes, text="Cerrar"))
    top, bottom = sheet_span(nodes)
    m = re.findall(r"(\d+)", sh("wm density"))
    least = 48 * int(m[-1]) / 160 - 2 if m else 0
    small = [(n["box"], n.get("class")) for n in nodes if n.get("clickable") == "true"
             and n["box"][3] - n["box"][1] < least and n["box"][3] < bottom and n["box"][1] > top]
    check("sheet: every row is 48 dp high at least", not small, str(small[:4]))
    chip = None
    for _ in range(4):
        chip = next((n for n in nodes if n.get("text") == "Gestos" and n["box"][3] <= top and n["box"][2] < W * 0.97), None)
        if chip:
            break
        strip = next((n for n in nodes if n.get("class") == "android.widget.HorizontalScrollView"), None)
        if not strip:
            break
        y = center(strip)[1]
        swipe(int(W * 0.8), y, int(W * 0.4), y, 400)
        nodes, _raw = stable_dump()
    if check("sheet: the sections are listed on top", chip):
        tap(chip)
        nodes, _raw = stable_dump()
        shot("settings_sections")
        check("sheet: a tap on a section goes to it", in_sheet(nodes, "Deslizar hacia arriba"))
        check("sheet: Cerrar is still in view", find(nodes, text="Cerrar"))
    tap_text(nodes, "Cerrar")
    time.sleep(1)
    nodes, _raw = dump()
    check("sheet: Cerrar closes it", find(nodes, rid="clock") and not find(nodes, text="Cerrar"))


def double_tap(x, y, gap=0.15):
    """Both taps are started at once, the second held back: one after the other, the time the
    command takes to start would put them too far apart to be a double tap."""
    sh(f"input tap {x} {y} & sleep {gap}; input tap {x} {y}; wait")
    time.sleep(1.5)


def gesture_settings():
    """Choosing what each gesture does; none of them may end up doing nothing without saying why."""
    left, right, twice = "Deslizar a la izquierda", "Deslizar a la derecha", "Doble toque"
    if check("gesture: a row opens its choices", personalize_open(left)):
        nodes = shot("gesture_chooser")
        check("gesture: all the choices are there", all(find(nodes, text=t) for t in ("Nada", "Todas las apps", "Google", "Una app…")))
        tap_text(nodes, "Nada")
        time.sleep(1)
        nodes, _raw = stable_dump()
        check("gesture: the last way to the app list cannot be taken away", row_value(nodes, left) == "Todas las apps",
              str(row_value(nodes, left)))
    home()

    if personalize_open(right):
        tap_text(dump()[0], "Una app…")
        time.sleep(2)
        nodes = shot("gesture_pick_app")
        check("gesture: Una app… opens the list to choose from", find(nodes, rid="recyclerView"))
        back()
        time.sleep(1.5)
        nodes, _raw = stable_dump()
        row = in_sheet(nodes, right)
        check("gesture: going back leaves it as it was, in the same place", row and row_value(nodes, right) == "Calendario",
              str(row_value(nodes, right)))
        if row:
            tap(row)
            tap_text(dump()[0], "Una app…")
            time.sleep(2)
            n = find(dump()[0], text="Chrome", rid="appTitle")
            if check("gesture: an app to choose is in view", n):
                tap(n)
                time.sleep(2)
                nodes = shot("gesture_app_chosen")
                check("gesture: the row names the app", row_value(nodes, right) == "Abrir Chrome", str(row_value(nodes, right)))
                home()
                swipe(int(W * 0.15), int(H * 0.5), int(W * 0.85), int(H * 0.5))
                time.sleep(2)
                check("gesture: the swipe opens the app chosen", focus() == "com.android.chrome", focus())
                home()
                if personalize_open(right):
                    tap_text(dump()[0], "Calendario")
    home()

    # Locking needs Android's permission: ask for it, or stop using the gesture
    x, y = empty_spot()
    asked = None
    for gap in (0.15, 0.1, 0.2, 0.25, 0.15):
        double_tap(x, y, gap)
        nodes, _raw = dump()
        asked = find(nodes, text="No usarlo")
        if asked:
            break
    shot("lock_ask")
    if check("gesture: the double tap asks for the permission to lock", asked and find(nodes, text="Permitir")
             and find(nodes, contains="Android te pide")):
        tap(asked)
        time.sleep(1)
        home()
        if personalize_open(twice):
            home()
            find_in = home_menu("Ajustes", "Settings") and find_in_personalize(twice)
            nodes, _raw = dump()
            check("gesture: No usarlo leaves the double tap doing nothing", find_in and row_value(nodes, twice) == "Nada",
                  str(row_value(nodes, twice)))
            if find_in:
                tap(find_in)
                tap_text(dump()[0], "Bloquear pantalla")
                time.sleep(1.5)
                nodes, _raw = dump()
                if check("gesture: choosing to lock asks for it at once", find(nodes, text="Permitir")):
                    tap_text(nodes, "Permitir")
                    time.sleep(2)
                    shot("lock_android_asks")
                    check("gesture: Permitir opens Android's own question", focus() != PKG, focus())
                    back()
    home()


def widgets():
    """Widgets, more favourites than room, and the wallpaper chooser."""
    nodes = go_home()
    # ------------------------------------------------------------ home menu and widgets
    long_press(empty_spot())
    nodes = shot("home_menu")
    check("home: long press on empty space opens the home menu",
          all(find(nodes, text=t) for t in ("Añadir widget", "Fondo de pantalla", "Ajustes"))
          and not find(nodes, text="Personalizar inicio"))
    back()

    first_widget = add_widget(sys.argv[2:] or ["Agenda", "Schedule"])
    home()
    time.sleep(2)
    nodes = shot("home_one_widget")
    heads = widget_headers(nodes)
    check("widgets: the first widget is on the home screen", len(heads) == 1, f"{first_widget} {len(heads)}")
    if heads:
        check("widgets: shown as the app draws them, no header of ours",
              not any("plegar" in n.get("content-desc", "").lower() for n in nodes), first_widget)
        first_name = widget_titles(nodes)[0]
        open_box = heads[0]["box"]
        check("widgets: the widget is tall enough to read", open_box[3] - open_box[1] > H * 0.15, str(open_box))
        # Until Calendar answers, Android shows a card with its icon. What it sends must reach the
        # widget with nothing else done: once made the default launcher, home had stopped listening
        # to its widgets until another app had been opened (nothing in this part has opened one)
        began = time.time()
        shown = False
        while not shown and time.time() < began + 60:
            shown = widget_drawn(dump()[0], first_name)
            if not shown:
                time.sleep(2)
        check("widgets: a widget just added gets drawn by itself", shown, f"{time.time() - began:.0f} s")
        shot("widget_drawn")
        # A tap goes to the widget itself: its app opens
        tap_widget(first_name)
        home()
        time.sleep(1.5)
        nodes, _raw = dump()

        long_press(widget_headers(nodes)[0])
        nodes = shot("widget_menu")
        check("widgets: a long press on the widget opens its menu",
              all(find(nodes, text=t) for t in ("Más alto", "Más bajo", "Añadir widget", "Quitar widget")))
        check("widgets: the long press does not also open the widget's app", focus() == PKG, focus())
        shorter = find(nodes, text="Más bajo")
        if shorter:
            tap(shorter)
            tap(shorter)
            tap(shorter)
        back()
        nodes = shot("widget_shorter")
        small_box = find(nodes, rid="homeWidgets")["box"]
        check("widgets: Más bajo makes it shorter", small_box[3] - small_box[1] < open_box[3] - open_box[1] - 100,
              f"{open_box} -> {small_box}")

    # A widget with its own set-up screen: the screen must open, and finishing it adds the widget
    second_widget = add_widget(["Digital"])
    time.sleep(2)
    nodes = shot("widget_setup_screen")
    if check("widgets: a widget's own set-up screen opens", focus() != PKG, focus()):
        check("widgets: choosing on its set-up screen comes back home", finish_widget_setup(), focus())
        if focus() != PKG:
            back()
    home()
    time.sleep(2)
    nodes = shot("home_after_setup_widget")
    if len(widget_headers(nodes)) < 2:
        print("set-up screen left without a widget; adding one that needs no set-up", flush=True)
        second_widget = add_widget(["Analógico", "Analog", "Vista de mes"])
        finish_widget_setup()
    home()
    time.sleep(2)
    nodes = shot("home_two_widgets")
    heads = widget_headers(nodes)
    check("widgets: a second widget is added under the first", len(heads) == 2, f"{second_widget} {len(heads)}")
    if len(heads) == 2:
        order = widget_titles(nodes)
        long_press(heads[1])
        nodes, _raw = dump()
        check("widgets: the second one can move up", find(nodes, text="Subir"))
        tap_text(nodes, "Subir")
        time.sleep(2)
        nodes = shot("widgets_swapped")
        check("widgets: Subir swaps their order", widget_titles(nodes) == order[::-1],
              f"{order} -> {widget_titles(nodes)}")
        # And back again, several times: moving widgets once crashed the launcher
        for i in range(3):
            heads = widget_headers(nodes)
            if len(heads) < 2:
                break
            long_press(heads[1])
            nodes, _raw = dump()
            tap_text(nodes, "Subir")
            time.sleep(1.5)
            nodes, _raw = dump()
        check("widgets: moving them back and forth keeps the launcher up",
              focus() == PKG and len(widget_headers(nodes)) == 2, focus())
        tap_widget(order[0], "with another one beside it")
        home()

    # ------------------------------------------------------------ more favourites than room
    open_drawer()
    extra = add_favourites("Ajustes", "Archivos", "Fotos", "Gmail", "Google", "Maps", "Mensajes", "Reloj", "Teléfono", "YouTube")
    print("extra favourites:", extra, flush=True)
    home()
    nodes = shot("home_many_favourites")
    favs = favourites(nodes)
    scroll = find(nodes, rid="homeAppsScroll")
    check("home: two widgets leave room for the favourites", scroll and scroll["box"][3] - scroll["box"][1] > H * 0.16,
          str(scroll and scroll["box"]))
    if scroll and favs:
        l, t, r, b = scroll["box"]
        inside = [n for n in favs if n["box"][1] >= t - 2 and n["box"][3] <= b + 2]
        check("home: every favourite is in view, no scrolling needed", len(inside) == 4 + extra,
              f"{len(inside)} of {4 + extra}: {[n['text'] for n in inside]}")
        columns = sorted({n["box"][0] // 50 for n in inside})
        print("favourite columns (x/50):", columns, flush=True)
        visible = [n for n in favs if n["box"][1] >= t and n["box"][3] <= b]
        if visible:
            name = visible[0]["text"]
            tap(visible[0])
            time.sleep(2.5)
            check("home: a favourite in the long list opens", focus() != PKG, f"{name} -> {focus()}")
            home()
        nodes, _raw = dump()
        scroll = find(nodes, rid="homeAppsScroll")
        l, t, r, b = scroll["box"]
        swipe(int(W * 0.8), (t + b) // 2, int(W * 0.15), (t + b) // 2)
        nodes, _raw = dump()
        check("home: a swipe to the left over the favourites opens the app list", find(nodes, rid="recyclerView"))
        home()
        nodes, _raw = dump()
        card = find(nodes, rid="homeWidgets")
        if card:
            y = (card["box"][1] + card["box"][3]) // 2
            swipe(int(W * 0.8), y, int(W * 0.15), y)
            nodes, _raw = dump()
            check("home: a swipe to the left over a widget opens the app list", find(nodes, rid="recyclerView"))
            home()
        nodes, _raw = dump()
        clock = find(nodes, rid="clock")
        if clock:
            x, y = center(clock)
            swipe(int(W * 0.8), y, int(W * 0.15), y)
            nodes, _raw = dump()
            check("home: a swipe to the left over the clock row opens the app list", find(nodes, rid="recyclerView"))
            home()

    # Remove one widget, then gestures on the free space
    nodes, _raw = dump()
    heads = widget_headers(nodes)
    if len(heads) == 2:
        undo_time(20000)
        was = widget_titles(nodes)
        long_press(heads[0])
        nodes, _raw = dump()
        tap_text(nodes, "Quitar widget")
        nodes = shot("undo_widget")
        check("undo: a widget taken off leaves a bar to put it back", len(widget_headers(nodes)) == 1
              and find(nodes, text="Widget quitado") and find(nodes, text="Deshacer"))
        tap_text(nodes, "Deshacer")
        time.sleep(2)
        nodes, _raw = dump()
        heads = widget_headers(nodes)
        check("undo: the widget is back in its place, the bar gone",
              widget_titles(nodes) == was and not find(nodes, text="Deshacer"), f"{was} -> {widget_titles(nodes)}")
        undo_time(0)
        long_press(heads[0])
        nodes, _raw = dump()
        tap_text(nodes, "Quitar widget")
        time.sleep(2)
        nodes = shot("home_widget_removed")
        check("widgets: Quitar widget takes it off", len(widget_headers(nodes)) == 1)

    # A widget drawn the way Google Calendar is once signed in (images, backgrounds, a list).
    # On the phone that showed "No se ha podido añadir el widget" in its place.
    unstop_probe()
    home()
    probe = add_widget(["Probe widget"])
    home()
    time.sleep(3)
    nodes = shot("widget_probe")
    drawn, error = probe_on_home(nodes)
    check("widgets: a widget with images, backgrounds and a list is drawn (like Calendar signed in)", drawn,
          f"{probe} error={error and (error.get('text') or error.get('content-desc'))!r}")
    check("widgets: its image from a resource and its bitmap are there",
          find(nodes, contains="Probe icon") and find(nodes, contains="Probe bitmap"))
    check("widgets: no error shown in place of the widget", not error)
    title = find(nodes, text="Probe OK")
    if title:
        long_press(title)
        nodes, _raw = dump()
        tap_text(nodes, "Quitar widget")
        time.sleep(2)
        nodes, _raw = dump()
        check("widgets: the probe widget comes off again", not find(nodes, text="Probe OK"))

    # ------------------------------------------------------------ wallpapers
    if home_menu("Fondo de pantalla", "Wallpaper"):
        time.sleep(3)
        nodes = shot("wallpaper_chooser")
        check("wallpaper: the chooser opens with designs to pick", find(nodes, contains="Fondo Medianoche"))
        check("wallpaper: a photo from the gallery is offered first", find(nodes, contains="galería"))
        last = None
        for _ in range(30):
            swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.3), 400)
            time.sleep(0.8)
            nodes, _raw = dump()
            last = find(nodes, contains="Fondo Seda")
            if last:
                break
        nodes = shot("wallpaper_chooser_scrolled")
        check("wallpaper: the list goes on to the last design", last)
        back()
    check("wallpaper: designs can be applied", len(apply_wallpapers(3)) == 3)


def calm_home():
    """Everything off home again but four favourites."""
    nodes = go_home()
    # ------------------------------------------------------------ a calm home: no widgets, four favourites
    for _ in range(3):
        nodes, _raw = dump()
        heads = widget_headers(nodes)
        if not heads:
            break
        long_press(heads[0])
        nodes, _raw = dump()
        tap_text(nodes, "Quitar widget")
        time.sleep(2)
    for _ in range(14):
        nodes, _raw = dump()
        favs = favourites(nodes)
        if len(favs) <= 4:
            break
        bar = find(nodes, text="Deshacer")
        if bar:
            # A tap on its text sends it away: it could be over the last favourite
            tap((int(W * 0.3), center(bar)[1]))
        long_press(favs[-1])
        nodes, _raw = dump()
        if not tap_text(nodes, "Quitar de la pantalla principal"):
            back()
        time.sleep(1.2)
    nodes = shot("home_calm")
    check("home: favourites can be taken off from home", len(favourites(nodes)) == 4, str(len(favourites(nodes))))


def agenda():
    """The launcher's own agenda, its calendars and hiding events."""
    nodes = go_home()
    # ------------------------------------------------------------ the launcher's own agenda
    made = make_calendar_events()
    # The launcher's own agenda is off unless chosen: the Calendar widget is the default
    values = personalize("Agenda en inicio")
    check("agenda: can be switched on in Personalize", values and row_value_list(values, "Agenda en inicio") == "Sí",
          str(values and values[:14]))
    answer_dialogs("agenda")
    shown_day = time.gmtime(made / 1000).tm_mday if made else None
    # Leave home and come back so it reads the calendar again
    open_drawer()
    home()
    time.sleep(3)
    nodes = shot("home_agenda")
    agenda = find(nodes, rid="homeAgenda")
    check("agenda: the card is on home", agenda is not None)
    if made:
        check("agenda: lists the coming events", find(nodes, contains="Reunion de equipo") and find(nodes, contains="Dentista"),
              str([n.get("text") for n in nodes if "homeAgenda" in n["anc"] and n.get("text")][:20]))
    else:
        print("agenda: no test calendar could be made; events not checked", flush=True)
    if made:
        lefts = [find(nodes, text=t)["box"][0] for t in ("Reunion de equipo", "Dentista", "Cena con amigos") if find(nodes, text=t)]
        check("agenda: the titles line up in a column", len(lefts) >= 2 and max(lefts) - min(lefts) <= 1, str(lefts))
    check("agenda: the four favourites stay in view", len(favourites(nodes)) == 4, str(len(favourites(nodes))))
    open_drawer()
    home()
    time.sleep(2)
    nodes, _raw = dump()
    check("agenda: still there after the app list and back", find(nodes, rid="homeAgenda") is not None)
    cells = [n for n in nodes if "homeAgenda" in n["anc"] and re.search(r" \d{1,2}$", n.get("content-desc", ""))]
    check("agenda: the week strip has seven days", len(cells) == 7, str([n.get("content-desc") for n in cells]))
    cell = next((n for n in cells if shown_day and n["content-desc"].endswith(f" {shown_day}")), None)
    if cell:
        tap(cell)
        time.sleep(1)
        nodes = shot("agenda_day_unfolded")
        check("agenda: a tap on a day unfolds it", find(nodes, contains="Reunion de equipo")
              and find(nodes, contains="Nuevo evento") and find(nodes, contains="Abrir en Calendar"))
        check("agenda: the favourites stay on screen while it is unfolded", len(favourites(nodes)) == 4,
              str(len(favourites(nodes))))
        tap(cell)
        time.sleep(1)
        nodes, _raw = dump()
        check("agenda: a second tap folds it", len(favourites(nodes)) == 4 and not find(nodes, contains="Nuevo evento"),
              str(len(favourites(nodes))))
        tap(cell)
        time.sleep(1)
        back()
        nodes, _raw = dump()
        check("agenda: back folds it too, and stays home", find(nodes, rid="clock") and len(favourites(nodes)) == 4
              and not find(nodes, contains="Nuevo evento"), str(len(favourites(nodes))))
    if len(cells) == 7:
        long_press(cells[3])
        time.sleep(2)
        check("agenda: long press on a day starts a new event", focus() != PKG, focus())
        shot("agenda_new_event")
        home()
        time.sleep(1.5)
    nodes, _raw = dump()
    row = find(nodes, contains="Reunion de equipo")
    if row:
        sent_before = calendar_views_sent()
        tap(row)
        time.sleep(3)
        # Calendar with no Google account (a fresh emulator) may close again at once:
        # what counts is that the launcher asked it to show the event
        top = focus()
        check("agenda: tapping an event opens it in the calendar",
              top != PKG or calendar_views_sent() > sent_before, f"{top}, views sent {sent_before} -> {calendar_views_sent()}")
        shot("agenda_event_opened")
        home()
        time.sleep(1.5)

    # ------------------------------------------------------------ choosing the agenda's calendars
    if made and personalize_open("Calendarios"):
        nodes = shot("calendar_chooser")
        prueba = calendar_row(nodes, "Prueba")
        check("calendars: the chooser lists the phone's calendars, ticked", prueba is not None
              and prueba.get("checked") == "true", str([n.get("content-desc") for n in nodes if n.get("checkable") == "true"]))
        if prueba:
            tap(prueba)
            nodes, _raw = dump()
            prueba = calendar_row(nodes, "Prueba")
            check("calendars: a tap unticks one", prueba is not None and prueba.get("checked") == "false")
        back()
        time.sleep(0.8)
        back()
        home()
        time.sleep(2.5)
        nodes = shot("agenda_calendar_left_out")
        check("calendars: its events leave the agenda", find(nodes, rid="homeAgenda") is not None
              and not find(nodes, contains="Reunion de equipo"),
              str([n.get("text") for n in nodes if "homeAgenda" in n["anc"] and n.get("text")][:12]))
        if personalize_open("Calendarios"):
            nodes, _raw = dump()
            prueba = calendar_row(nodes, "Prueba")
            if prueba:
                tap(prueba)
            back()
            time.sleep(0.8)
            back()
        home()
        time.sleep(2.5)
        nodes, _raw = dump()
        check("calendars: ticked again, its events come back", find(nodes, contains="Reunion de equipo"))

    # ------------------------------------------------------------ hiding one event from home
    if made:
        home()
        time.sleep(1.5)
        nodes, _raw = dump()
        row = find(nodes, contains="Dentista")
        check("hide event: the event is on the agenda to begin with", row is not None)
        if row:
            long_press(row)
            nodes = shot("agenda_event_menu")
            check("hide event: a long press on an event offers to hide it, or its calendar",
                  find(nodes, text="Ocultar este evento") and find(nodes, contains="Ocultar el calendario «Prueba»"),
                  str([n.get("text") for n in nodes if n.get("text")][:12]))
            check("hide event: the long press does not also open the event", focus() == PKG, focus())
            tap_text(nodes, "Ocultar este evento")
            time.sleep(2.5)
            home()
            time.sleep(2)
            nodes = shot("agenda_event_hidden")
            check("hide event: it leaves the agenda, the others stay",
                  not find(nodes, contains="Dentista") and find(nodes, contains="Reunion de equipo"),
                  str([n.get("text") for n in nodes if "homeAgenda" in n["anc"] and n.get("text")][:12]))
            if personalize_open("Eventos ocultos"):
                nodes = shot("agenda_hidden_events")
                entry = find(nodes, contains="Volver a mostrar Dentista")
                check("hide event: Eventos ocultos lists it, hidden always", entry is not None and find(nodes, text="Siempre"),
                      str([n.get("text") for n in nodes if n.get("text")][:12]))
                if entry:
                    tap(entry)
                nodes, _raw = dump()
                check("hide event: a tap shows it again (the list empties)", not find(nodes, contains="Volver a mostrar Dentista"))
                back()
                time.sleep(0.8)
                back()
            home()
            time.sleep(2.5)
            nodes, _raw = dump()
            check("hide event: back on the agenda", find(nodes, contains="Dentista"))


def home_options():
    """Icons, ring, names and letters."""
    nodes = go_home()
    # ------------------------------------------------------------ home options
    nodes = shot("home_before_icons")
    favs = favourites(nodes)
    before_png = f"{OUT}/{step_no:02d}_home_before_icons.png"
    icon_box = favs[0]["box"] if favs else None
    values = personalize("Iconos en favoritos")
    check("home icons: can be switched on", values and row_value_list(values, "Iconos en favoritos") == "Sí",
          str(values and values[:16]))
    home()
    time.sleep(2)
    nodes = shot("home_icons")
    favs = favourites(nodes)
    after_png = f"{OUT}/{step_no:02d}_home_icons.png"
    change = icon_change(before_png, after_png, icon_box) if icon_box else 0
    check("home icons: each favourite gets its icon beside the name", change > 12, f"mean change {change:.1f}")
    check("home icons: the four favourites stay", len(favs) == 4, str(len(favs)))
    personalize("Iconos en favoritos")
    home()
    time.sleep(1.5)

    values = personalize("Anillo del reloj")
    check("clock ring: can be switched off", values and row_value_list(values, "Anillo del reloj") == "No",
          str(values and values[:16]))
    home()
    time.sleep(1.5)
    nodes = shot("home_no_ring")
    check("clock ring: off, the clock stays and the ring goes", find(nodes, rid="clock") and not find(nodes, rid="dayRing"))
    personalize("Anillo del reloj")
    home()
    time.sleep(1.5)
    nodes, _raw = dump()
    check("clock ring: on again", find(nodes, rid="dayRing") is not None)

    # A new name for a favourite, on home only
    favs = favourites(nodes)
    plain = [n for n in favs if n["text"].isascii() and n["text"].isalpha()]
    if plain:
        old_name = plain[0]["text"]
        long_press(plain[0])
        nodes, _raw = dump()
        if check("rename: the favourite's menu offers Renombrar", tap_text(nodes, "Renombrar")):
            time.sleep(1.5)
            sh("input keyevent KEYCODE_MOVE_END")
            sh("input keyevent " + " ".join(["67"] * 20))
            sh("input text Navegador")
            time.sleep(0.5)
            nodes = shot("rename_favourite")
            check_above_keyboard("rename", nodes)
            tap_text(nodes, "Guardar")
            time.sleep(1.5)
            home()
            nodes, _raw = dump()
            names = [n["text"] for n in favourites(nodes)]
            check("rename: the new name shows on home", "Navegador" in names and old_name not in names, str(names))
            fav = find(nodes, text="Navegador")
            if fav:
                long_press(fav)
                nodes, _raw = dump()
                if tap_text(nodes, "Renombrar"):
                    time.sleep(1.5)
                    sh("input keyevent KEYCODE_MOVE_END")
                    sh("input keyevent " + " ".join(["67"] * 20))
                    sh(f"input text {old_name}")
                    nodes, _raw = dump()
                    tap_text(nodes, "Guardar")
                    time.sleep(1.5)
            home()
            nodes, _raw = dump()
            check("rename: and back to its name", old_name in [n["text"] for n in favourites(nodes)])
        else:
            back()

    # The letters over the app list can go
    open_drawer()
    nodes, _raw = dump()
    first_top = [n for n in nodes if n.get("resource-id", "").endswith("/appTitle")][:1]
    values = personalize("Letras guía")
    check("letters: can be switched off", values and row_value_list(values, "Letras guía") == "No", str(values and values[-16:]))
    open_drawer()
    nodes = shot("drawer_no_letters")
    now_top = [n for n in nodes if n.get("resource-id", "").endswith("/appTitle")][:1]
    check("letters: off, the list closes up", first_top and now_top and now_top[0]["box"][1] < first_top[0]["box"][1] - 40,
          f"{first_top and first_top[0]['box']} -> {now_top and now_top[0]['box']}")
    personalize("Letras guía")
    home()


def looks():
    """Fonts, sizes, clock, date, phrase, alignment, corner button, icons."""
    nodes = go_home()
    # ------------------------------------------------------------ more ways to make it one's own
    # The font: every typeface listed in itself; picking one builds the screens again in it
    if check("font: Tipografía opens the list of fonts", personalize_open("Tipografía")):
        nodes = shot("font_chooser")
        names = ["Manrope", "Outfit", "Nunito (redondeada)", "Lora (serif)", "Space Grotesk", "Del sistema",
                 "Monoespaciada", "Estrecha"]
        missing = [name for name in names if not find(nodes, text=name)]
        check("font: all eight fonts are offered", not missing, str(missing))
        tap_text(nodes, "Lora (serif)")
        time.sleep(4)
        home()
        nodes = shot("home_font_lora")
        check("font: the launcher comes back in Lora", focus() == PKG and find(nodes, rid="clock") is not None, focus())
        values = personalize()
        check("font: Personalize shows Lora", values and row_value_list(values, "Tipografía") == "Lora (serif)",
              str(values and values[:20]))
        open_drawer()
        shot("drawer_font_lora")
        home()
        if personalize_open("Tipografía"):
            nodes, _raw = dump()
            tap_text(nodes, "Manrope")
            time.sleep(4)
        home()
        values = personalize()
        check("font: and back to Manrope", values and row_value_list(values, "Tipografía") == "Manrope",
              str(values and values[:20]))
    home()

    clock = find(dump()[0], rid="clock")
    clock_h = clock["box"][3] - clock["box"][1] if clock else 0

    # A big clock with no ring, the day under it
    values = personalize("Estilo del reloj")
    check("clock style: can be Grande", values and row_value_list(values, "Estilo del reloj") == "Grande",
          str(values and values[:20]))
    home()
    time.sleep(1.5)
    nodes = shot("home_clock_large")
    clock = find(nodes, rid="clock")
    date = find(nodes, rid="date")
    check("clock style: a big clock, no ring", clock and not find(nodes, rid="dayRing")
          and clock["box"][3] - clock["box"][1] > clock_h * 1.5, str(clock and clock["box"]))
    check("clock style: the date sits under the clock", clock and date and date["box"][1] >= clock["box"][3] - 8,
          f"{clock and clock['box']} {date and date['box']}")
    check("clock style: the four favourites stay", len(favourites(nodes)) == 4, str(len(favourites(nodes))))
    personalize("Estilo del reloj")
    home()
    time.sleep(1.5)
    nodes, _raw = dump()
    check("clock style: back to the ring", find(nodes, rid="dayRing") is not None)

    # How the date is written
    date_before = (find(nodes, rid="date") or {}).get("text", "")
    values = personalize("Formato de fecha")
    shown = values and row_value_list(values, "Formato de fecha")
    home()
    time.sleep(1)
    nodes = shot("home_date_short")
    date_now = (find(nodes, rid="date") or {}).get("text", "")
    check("date format: home shows the format chosen", shown and date_now == shown and date_now != date_before,
          f"{date_before!r} -> {date_now!r} (row {shown!r})")
    values = personalize("Formato de fecha", "Formato de fecha")
    home()
    time.sleep(1)
    nodes, _raw = dump()
    date_now = (find(nodes, rid="date") or {}).get("text", "")
    check("date format: can be all numbers", any(c.isdigit() for c in date_now) and "/" in date_now, repr(date_now))
    personalize("Formato de fecha")
    home()
    nodes, _raw = dump()
    check("date format: and back to the first one", (find(nodes, rid="date") or {}).get("text", "") == date_before)

    # A line of one's own under the date
    if check("phrase: the field opens", personalize_open("Frase personal")):
        sh("input text Paso%sa%spaso")
        time.sleep(0.5)
        nodes = shot("phrase_field")
        check_above_keyboard("phrase", nodes)
        tap_text(nodes, "Guardar")
        time.sleep(1)
        close_personalize()
        nodes = shot("home_phrase")
        phrase = find(nodes, rid="homePhrase")
        check("phrase: shows under the date", phrase and phrase.get("text") == "Paso a paso", str(phrase and phrase.get("text")))
        if personalize_open("Frase personal"):
            sh("input keyevent KEYCODE_MOVE_END")
            sh("input keyevent " + " ".join(["67"] * 20))
            nodes, _raw = dump()
            tap_text(nodes, "Guardar")
            time.sleep(1)
            close_personalize()
        nodes, _raw = dump()
        check("phrase: empty, it goes", find(nodes, rid="homePhrase") is None)
    home()

    # Alignment of the home screen
    values = personalize("Alineación")
    check("alignment: can be centred", values and row_value_list(values, "Alineación") == "Centrado", str(values and values[:24]))
    home()
    time.sleep(1.5)
    nodes = shot("home_centred")
    favs = favourites(nodes)
    check("alignment: the favourites still open", len(favs) == 4)
    clock = find(nodes, rid="clock")
    date = find(nodes, rid="date")
    if clock and date:
        middle = (clock["box"][0] + date["box"][2]) / 2
        check("alignment: the clock and the day move to the middle too", abs(middle - W / 2) < W * 0.12,
              f"{clock['box']} {date['box']}")
    values = personalize("Alineación", "Alineación")
    check("alignment: back to the left", values and row_value_list(values, "Alineación") == "Izquierda",
          str(values and values[:24]))
    home()

    # The corner button: torch, phone, nothing, camera
    values = personalize("Botón de la esquina")
    check("corner: can be the torch", values and row_value_list(values, "Botón de la esquina") == "Linterna",
          str(values and values[:30]))
    home()
    time.sleep(1)
    nodes = shot("home_corner_torch")
    corner = find(nodes, rid="homeCamera")
    check("corner: the button says Linterna", corner and corner.get("content-desc") == "Linterna",
          str(corner and corner.get("content-desc")))
    if corner:
        tap(corner)
        time.sleep(1)
        check("corner: the torch keeps the launcher in front", focus() == PKG, focus())
        nodes, _raw = dump()
        corner = find(nodes, rid="homeCamera")
        if corner and corner.get("content-desc") == "Apagar la linterna":
            tap(corner)
    personalize("Botón de la esquina")
    home()
    time.sleep(1)
    nodes, _raw = dump()
    corner = find(nodes, rid="homeCamera")
    if check("corner: can be the phone", corner and corner.get("content-desc") == "Teléfono", str(corner and corner.get("content-desc"))):
        tap(corner)
        time.sleep(2)
        check("corner: the phone button opens the dialer", focus() != PKG, focus())
    home()
    personalize("Botón de la esquina")
    home()
    time.sleep(1)
    nodes, _raw = dump()
    check("corner: can be nothing", find(nodes, rid="homeCamera") is None)
    personalize("Botón de la esquina")
    home()
    time.sleep(1)
    nodes, _raw = dump()
    check("corner: and the camera again", (find(nodes, rid="homeCamera") or {}).get("content-desc") == "Cámara")

    # Icons in black and white (seen with the icons beside the favourites)
    personalize("Iconos en favoritos")
    home()
    time.sleep(2)
    nodes = shot("home_icons_colour")
    favs = favourites(nodes)
    colour_png = f"{OUT}/{step_no:02d}_home_icons_colour.png"
    values = personalize("Iconos en blanco y negro")
    check("mono icons: can be switched on", values and row_value_list(values, "Iconos en blanco y negro") == "Sí",
          str(values and values[:20]))
    home()
    time.sleep(2)
    nodes = shot("home_icons_mono")
    mono_png = f"{OUT}/{step_no:02d}_home_icons_mono.png"
    if favs:
        before = max(icon_saturation(colour_png, f["box"]) for f in favs)
        after = max(icon_saturation(mono_png, f["box"]) for f in favourites(nodes) or favs)
        check("mono icons: the icons lose their colour", before > 40 and after < min(25, before * 0.3), f"saturation {before:.0f} -> {after:.0f}")
    open_drawer()
    shot("drawer_icons_mono")
    personalize("Iconos en blanco y negro")
    personalize("Iconos en favoritos")
    home()


SIZES = {"Todo el lanzador": (80, 150), "Reloj": (70, 140), "Fecha y batería": (80, 150),
         "Favoritos": (70, 160), "Agenda": (80, 150), "Lista de apps": (80, 160)}


def size_bar(label):
    """The slider of one part of the launcher, wholly in view in the open Tamaño del texto sheet."""
    for x1, y1 in ((0.85, 0.25), (0.85, 0.25), (0.2, 0.9), (0.2, 0.9)):
        nodes, _raw = stable_dump()
        top, bottom = sheet_span(nodes)
        bar = next((n for n in nodes if "SeekBar" in n.get("class", "") and n.get("content-desc") == label
                    and n["box"][1] >= top and n["box"][3] <= bottom), None)
        if bar:
            return bar, nodes
        swipe(W // 2, top + int((bottom - top) * x1), W // 2, top + int((bottom - top) * y1), 500, rest=0.6)
    return None, nodes


def sizes_shown(nodes):
    texts = [n["text"] for n in nodes if n.get("text")]
    return {label: row_value_list(texts, label) for label in SIZES if label in texts}


def set_size(label, percent):
    """Taps the slider where that size is; answers what the sheet says it is now."""
    bar, nodes = size_bar(label)
    if not bar:
        return None
    low, high = SIZES[label]
    l, t, r, b = bar["box"]
    inset = int(16 * DENSITY)
    span = r - l - 2 * inset
    tap((l + inset + round(span * (percent - low) / (high - low)), (t + b) // 2))
    nodes, _raw = dump()
    return sizes_shown(nodes).get(label)


def height(n):
    return n["box"][3] - n["box"][1] if n else 0


def home_sizes():
    """How high each thing on home is written, and the width of the ring."""
    nodes, _raw = stable_dump()
    favs = favourites(nodes)
    ring = find(nodes, rid="dayRing")
    day = next((n for n in nodes if "homeAgenda" in n["anc"] and n.get("text", "").isdigit()), None)
    return {"clock": height(find(nodes, rid="clock")), "date": height(find(nodes, rid="date")),
            "info": height(find(nodes, rid="homeInfo")), "favourite": height(favs[0]) if favs else 0,
            "favourites": len(favs), "day": height(day), "ring": ring["box"][2] - ring["box"][0] if ring else 0}


def drawer_name():
    nodes = open_drawer()
    h = height(next((n for n in nodes if n.get("resource-id", "").endswith("/appTitle")), None))
    home()
    return h


def text_sizes():
    """Tamaño del texto: a slider for everything and one for each part of the launcher."""
    global DENSITY
    m = re.findall(r"density: (\d+)", sh("wm density"))
    DENSITY = int(m[-1]) / 160 if m else 2.625
    go_home()
    before, name_before = home_sizes(), drawer_name()
    print("sizes as designed:", before, name_before, flush=True)

    if not check("text size: the sheet opens", personalize_open("Tamaño del texto")):
        return
    nodes = shot("text_size_sheet")
    check("text size: everything starts at 100 %", sizes_shown(nodes).get("Todo el lanzador") == "100 %", str(sizes_shown(nodes)))
    check("text size: nothing to reset yet", not find(nodes, text="Restablecer"))
    seen = {}
    for label in SIZES:
        seen[label] = size_bar(label)[0] is not None
    check("text size: a slider for each part", all(seen.values()), str(seen))
    bars = [n for n in nodes if "SeekBar" in n.get("class", "")]
    check("text size: every slider is in view at once", len(bars) == len(SIZES)
          and all(height(n) >= 40 * DENSITY for n in bars), str([height(n) for n in bars]))
    # Moving over the sheet to scroll it must not move the sliders under the finger
    shown = {}
    for label in SIZES:
        shown.update(sizes_shown(size_bar(label)[1]))
    check("text size: scrolling the sheet changes nothing", set(shown.values()) == {"100 %"}, str(shown))

    # Step by step: one more than designed, which the old four sizes did not have
    check("text size: 5 % steps", set_size("Reloj", 105) == "105 %", str(sizes_shown(dump()[0])))

    # Each part at its biggest, one by one, with nothing else moving
    for label, key in (("Reloj", "clock"), ("Fecha y batería", "date"), ("Favoritos", "favourite"), ("Agenda", "day")):
        got = set_size(label, SIZES[label][1])
        shot("text_size_" + key)
        check(f"text size: {label} goes up to {SIZES[label][1]} %", got == f"{SIZES[label][1]} %", str(got))
        home()
        time.sleep(1)
        now = home_sizes()
        shot("home_big_" + key)
        check(f"text size: {label} is bigger on home", now[key] > before[key] * 1.15, f"{key} {before[key]} -> {now[key]}")
        others = [k for k in ("clock", "date", "favourite", "day") if k != key and abs(now[k] - before[k]) > 3]
        check(f"text size: {label} leaves the rest alone", not others and now["favourites"] == before["favourites"],
              f"{others} {now}")
        if key == "clock":
            check("text size: the ring grows with the clock", now["ring"] > before["ring"] * 1.1, f"{before['ring']} -> {now['ring']}")
        values = personalize()
        check(f"text size: Ajustes says it is made to measure ({label})",
              values and row_value_list(values, "Tamaño del texto") == "A medida", str(values and values[:16]))
        personalize_open("Tamaño del texto")
        nodes, _raw = dump()
        check(f"text size: Restablecer after {label}", tap_text(nodes, "Restablecer"))
        time.sleep(0.6)
    home()
    time.sleep(1)
    now = home_sizes()
    check("text size: Restablecer brings home back", all(abs(now[k] - before[k]) <= 3 for k in before), f"{before} -> {now}")

    personalize_open("Tamaño del texto")
    check("text size: the app list goes up to 160 %", set_size("Lista de apps", 160) == "160 %")
    home()
    open_drawer()
    shot("drawer_big")
    home()
    name = drawer_name()
    check("text size: the app list is bigger", name > name_before * 1.15, f"{name_before} -> {name}")

    # Every part at its biggest at once, and then everything on top: nothing may fall off the screen
    personalize_open("Tamaño del texto")
    for label in list(SIZES)[1:]:
        set_size(label, SIZES[label][1])
    home()
    time.sleep(1.5)
    nodes = shot("home_parts_biggest")
    favs = favourites(nodes)
    check("text size: all parts at their biggest, the favourites stay whole", len(favs) == before["favourites"]
          and all(n["box"][0] >= 0 and n["box"][2] <= W and n["box"][3] <= H for n in favs), str([n["box"] for n in favs]))
    clock, date = find(nodes, rid="clock"), find(nodes, rid="date")
    check("text size: the clock and the date do not touch", clock and date and
          (clock["box"][2] <= date["box"][0] or clock["box"][3] <= date["box"][1]), f"{clock and clock['box']} {date and date['box']}")

    personalize_open("Tamaño del texto")
    nodes, _raw = dump()
    tap_text(nodes, "Restablecer")
    check("text size: everything goes up to 150 %", set_size("Todo el lanzador", 150) == "150 %")
    shot("text_size_all")
    nodes, _raw = dump()
    tap_text(nodes, "Cerrar")
    time.sleep(4)
    nodes = shot("settings_biggest")
    row = in_sheet(nodes, "Tamaño del texto")
    check("text size: closing it leads back to Ajustes, at the same place", row, str([n["text"] for n in nodes if n.get("text")][:14]))
    check("text size: the row says 150 %", find(nodes, text="150 %"))
    # A finger pulling down on a row, with the sheet already at its top, is no tap on it
    row = in_sheet(nodes, "Fondo de pantalla")
    if check("settings: the first row is in view", row):
        x, y = center(row)
        for _ in range(3):
            touch("DOWN", x, y)
            for step in (0.02, 0.06, 0.12, 0.2):
                touch("MOVE", x, y + H * step)
            touch("UP", x, y + H * 0.2)
            time.sleep(0.8)
        nodes, _raw = dump()
        check("settings: pulling down on a row opens nothing", focus() == PKG and in_sheet(nodes, "Oscurecer fondo"),
              f"{focus()} {[n['text'] for n in nodes if n.get('text')][:8]}")
    # Labels keep room beside long values
    for label in ("Deslizar a la izquierda", "Modo noche (23:00 – 7:00)"):
        row = find_in_personalize(label)
        check(f"text size: at 150 % «{label}» has room", row and row["box"][2] - row["box"][0] > W * 0.25, str(row and row["box"]))
    shot("settings_biggest_gestures")
    back()
    home()
    now = home_sizes()
    nodes = shot("home_biggest")
    check("text size: at 150 % everything on home is bigger", all(now[k] > before[k] * 1.15 for k in ("clock", "date", "info", "favourite", "day")),
          f"{before} -> {now}")
    check("text size: at 150 % the favourites are all there", now["favourites"] == before["favourites"], str(now["favourites"]))
    open_drawer()
    shot("drawer_biggest")
    home()
    if personalize_open("Pausas, límites y horarios"):
        shot("control_biggest")
    home()

    # Small, and left with the home button: it applies, and Ajustes does not come back by itself
    personalize_open("Tamaño del texto")
    check("text size: everything goes down to 80 %", set_size("Todo el lanzador", 80) == "80 %")
    home()
    time.sleep(3)
    nodes = shot("home_smallest")
    check("text size: the home button closes it for good", find(nodes, rid="clock") and not find(nodes, text="Apariencia"))
    now = home_sizes()
    check("text size: at 80 % home is smaller", now["date"] < before["date"] and now["favourite"] < before["favourite"], f"{before} -> {now}")
    personalize_open("Tamaño del texto")
    nodes, _raw = dump()
    tap_text(nodes, "Restablecer")
    home()
    time.sleep(3)
    now = home_sizes()
    check("text size: and back as designed", all(abs(now[k] - before[k]) <= 3 for k in before), f"{before} -> {now}")


def list_and_system():
    """The settings sheet, the app list in its shapes, the system page."""
    nodes = go_home()
    # One design without widgets and with few favourites is checked at the end, on a clean home screen
    if home_menu("Ajustes", "Settings"):
        time.sleep(1.5)
        nodes = shot("personalize")
        check("personalize: opens with appearance, home and agenda",
              find(nodes, text="Apariencia") and find_in_personalize("Inicio") and find_in_personalize("Agenda"))
        check("personalize: the app list has its own options", find_in_personalize("Tamaño") and find_in_personalize("Fondo"))
        check("personalize: the gestures are further down", find_in_personalize("Deslizar hacia arriba"))
        back()

    # ------------------------------------------------------------ app list: size and background
    # Full screen is the default: the first app list of the run already showed it
    values = personalize("Tamaño", "Fondo")
    check("app list: can be a panel from below, on glass",
          values and "Panel desde abajo" in values and "Cristal" in values, str(values and values[:16]))
    nodes = open_drawer()
    nodes = shot("drawer_sheet_glass")
    title = find(nodes, rid="drawerTitle")
    check("app list: the panel leaves the top quarter free", title and H * 0.2 < title["box"][1] < H * 0.35,
          str(title and title["box"]))
    # The recent apps take a row at the top of the panel
    check("app list: the panel still lists apps", len(titles(nodes)) >= 6, str(len(titles(nodes))))
    home()
    values = personalize("Fondo")
    check("app list: clear background", values and "Transparente" in values, str(values and values[:16]))
    nodes = open_drawer()
    nodes = shot("drawer_sheet_clear")
    tap((W // 2, int(H * 0.12)))
    time.sleep(1.5)
    nodes, _raw = dump()
    check("app list: a tap above the panel closes it", find(nodes, rid="clock") and not find(nodes, rid="recyclerView"))
    check("app list: that tap opens nothing", focus() == PKG, focus())
    values = personalize("Fondo", "Tamaño")
    check("app list: back to dark and full screen", values and "Oscuro" in values and "Pantalla completa" in values,
          str(values and values[:16]))
    nodes = open_drawer()
    nodes = shot("drawer_full_screen")
    title = find(nodes, rid="drawerTitle")
    check("app list: full screen starts at the top", title and title["box"][1] < H * 0.08, str(title and title["box"]))
    home()

    # One menu: the system page hangs from the last row of Settings
    if check("settings: the system page is reached from Settings", personalize_open("Sistema y lanzador")):
        time.sleep(2)
        nodes = shot("settings")
        check("settings: the system page no longer repeats what Settings has",
              find(nodes, rid="setLauncher") and not find(nodes, text="Personalizar inicio")
              and not find(nodes, text="Posición de aplicaciones") and not find(nodes, text="Widgets"))
        tap_text(nodes, "De acuerdo")
        nodes = shot("settings_top")
        for _ in range(4):
            nodes, _raw = dump()
            row = find(nodes, text="Mostrar teclado automáticamente")
            if row and row["box"][3] < H * 0.9:
                break
            swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.45), 400)
        nodes = shot("settings_scrolled")
        toggle = find(nodes, rid="autoShowKeyboard")
        if check("settings: the keyboard switch is there, off", toggle and toggle.get("text") == "No",
                 toggle.get("text") if toggle else ""):
            tap(toggle)
            nodes, _raw = dump()
            check("settings: the keyboard switch turns on", find(nodes, rid="autoShowKeyboard").get("text") == "Sí")
        back()
        time.sleep(1.5)
        nodes = shot("settings_back_in_place")
        check("settings: back from the system page, the sheet is where it was", in_sheet(nodes, "Sistema y lanzador"))
        home()
        nodes, _raw = dump()
        check("settings: the home button closes the sheet", find(nodes, rid="clock") and not find(nodes, text="Sistema y lanzador"))
    home()

    # With the keyboard set to come up by itself, the list must still work above it
    nodes = open_drawer()
    time.sleep(1.5)
    nodes = shot("drawer_with_keyboard")
    if check("keyboard on: it comes up with the app list", keyboard_shown()):
        search = find(nodes, rid="search")
        ime_top = search["box"][3] if search else H // 2
        check("keyboard on: the search sits above the keyboard", search and search["box"][3] < H * 0.75, str(search and search["box"]))
        before = title_tops(nodes)
        swipe(W // 2, int(ime_top * 0.75), W // 2, int(ime_top * 0.25), 300)
        nodes = shot("drawer_with_keyboard_scrolled")
        after = title_tops(nodes)
        # By how far the names moved: a sliver of the first one may still show at the top
        moved = [before[t] - after[t] for t in before if t in after]
        check("keyboard on: the list still scrolls", moved and max(moved) > 40, f"moved up by {moved}")
        t = [n for n in nodes if n.get("resource-id", "").endswith("/appTitle") and n.get("text")]
        if t:
            tap(t[1] if len(t) > 1 else t[0])
            time.sleep(2.5)
            check("keyboard on: tapping an app opens it", focus() != PKG, focus())
    home()


def recents_backup_gestures():
    """Recents, order, backup, battery, accent and the gestures."""
    nodes = go_home()
    # Recent apps above the list, and the list by use
    open_drawer()
    time.sleep(1)
    nodes = shot("drawer_recents")
    recents = [n for n in nodes if n.get("content-desc", "").startswith("Reciente: ")]
    check("recents: the apps opened last are above the list", 1 <= len(recents) <= 5,
          str([n.get("content-desc") for n in recents]))
    if recents:
        tap(recents[0])
        time.sleep(2)
        check("recents: a tap opens the app", focus() != PKG, focus())
    home()
    values = personalize("Apps recientes")
    check("recents: can be switched off", values and row_value_list(values, "Apps recientes") == "No", str(values and values[-30:]))
    open_drawer()
    nodes, _raw = dump()
    check("recents: off, the row goes", not [n for n in nodes if n.get("content-desc", "").startswith("Reciente: ")])
    az_top = titles(nodes)[:1]
    personalize("Apps recientes")
    home()
    used = [n.get("content-desc", "")[len("Reciente: "):] for n in recents]
    values = personalize("Orden")
    check("order: can be by use", values and row_value_list(values, "Orden") == "Más usadas", str(values and values[-30:]))
    open_drawer()
    time.sleep(1)
    nodes = shot("drawer_most_used")
    top = titles(nodes)[:1]
    check("order: an app opened before comes first, not A to Z", top and top != az_top, f"{az_top} -> {top} {used}")
    check("order: no letters by use", find(nodes, rid="letterIndex") is None)
    personalize("Orden")
    open_drawer()
    nodes, _raw = dump()
    check("order: back to A to Z", find(nodes, rid="letterIndex") is not None)
    home()

    # Touch and motion
    values = personalize("Vibración al tocar", "Animaciones")
    check("general: vibration and animations can be switched off",
          values and row_value_list(values, "Vibración al tocar") == "No" and row_value_list(values, "Animaciones") == "No",
          str(values and values[-24:]))
    open_drawer()
    nodes, _raw = dump()
    check("general: without animations the list still opens", find(nodes, rid="recyclerView") is not None)
    home()
    values = personalize("Vibración al tocar", "Animaciones")
    check("general: and on again", values and row_value_list(values, "Vibración al tocar") == "Sí"
          and row_value_list(values, "Animaciones") == "Sí", str(values and values[-24:]))
    home()

    # A backup of the settings, saved and read back
    if check("backup: Exportar ajustes opens the file picker", personalize_open("Exportar ajustes") and focus() != PKG, focus()):
        time.sleep(1.5)
        nodes = shot("backup_save")
        tap_text(nodes, "Guardar", "GUARDAR", "Save", "SAVE")
        time.sleep(2)
        check("backup: saving comes back to the launcher", focus() == PKG, focus())
        home()
        personalize("Color de acento")
        if personalize_open("Importar ajustes"):
            time.sleep(1.5)
            nodes = shot("backup_open")
            # The file's name (its card picks it); the small preview button in the corner would only show it
            item = next((n for n in nodes if n.get("text", "").startswith("olauncher-")), None)
            if check("backup: the saved file is offered", item is not None):
                tap(item)
                time.sleep(4)
                home()
                values = personalize()
                check("backup: reading it brings the settings back", values and row_value_list(values, "Color de acento") == "Azul",
                      str(values and values[:20]))
        home()
        values = personalize()
        if values and row_value_list(values, "Color de acento") != "Azul":
            personalize(*["Color de acento"] * 5)
    home()

    # The ring around the clock is the battery level and follows it live
    sh("dumpsys battery unplug; dumpsys battery set level 37")
    time.sleep(2.5)
    nodes = shot("battery_ring_37")
    ring = find(nodes, rid="dayRing")
    check("battery ring: shows the level (37 %)", ring is not None and ring.get("content-desc", "").startswith("37"),
          ring.get("content-desc", "") if ring else "no ring")
    info = find(nodes, rid="homeInfo")
    check("battery ring: the text under the date agrees", info is not None and "37 %" in info.get("text", ""),
          info.get("text", "") if info else "no info line")
    sh("dumpsys battery set level 12")
    time.sleep(2.5)
    nodes, _raw = dump()
    # Android may offer its battery saver at a low level; say no and carry on
    if tap_text(nodes, "No, thanks", "No, gracias", "Cancel", "Cancelar"):
        time.sleep(1.5)
    nodes = shot("battery_ring_low_12")
    ring = find(nodes, rid="dayRing")
    check("battery ring: follows a change without reopening home",
          ring is not None and ring.get("content-desc", "").startswith("12"), ring.get("content-desc", "") if ring else "no ring")
    # On the charger: the ring fills again and the text says how it goes
    sh("dumpsys battery set level 60; dumpsys battery set status 2; dumpsys battery set ac 1")
    time.sleep(1.2)
    open(f"{OUT}/battery_plugged_in.png", "wb").write(adb("exec-out", "screencap", "-p").stdout)
    time.sleep(2)
    nodes = shot("battery_charging")
    info = find(nodes, rid="homeInfo")
    text = info.get("text", "") if info else ""
    check("charging: the text says it is charging", "cargando" in text or "llena en" in text, text)
    ring = find(nodes, rid="dayRing")
    check("charging: the ring shows the new level", ring is not None and ring.get("content-desc", "").startswith("60"),
          ring.get("content-desc", "") if ring else "no ring")
    sh("dumpsys battery reset")
    time.sleep(1.5)

    # Accent colour: a tap on the row moves to the next colour
    values = personalize("Color de acento")
    check("accent: can be changed", values and row_value_list(values, "Color de acento") == "Verde", str(values and values[-12:]))
    home()
    shot("home_accent_green")
    values = personalize(*["Color de acento"] * 5)
    check("accent: comes round to blue again", values and row_value_list(values, "Color de acento") == "Azul", str(values and values[-12:]))
    # Gestures on the free space of that calm home screen
    home()
    x, y = empty_spot()
    swipe(x, y, x, y - int(H * 0.3))
    time.sleep(1.5)
    check("gestures: swipe up opens Google search", focus() != PKG, focus())
    shot("after_swipe_up")
    home()
    swipe(int(W * 0.5), int(H * 0.1), int(W * 0.5), int(H * 0.4))
    time.sleep(1)
    shot("after_swipe_down")
    back()
    home()
    # The shade pulled down just before may still be settling: give it time, and one more try if needed
    time.sleep(2)
    for attempt in range(2):
        swipe(int(W * 0.15), int(H * 0.5), int(W * 0.85), int(H * 0.5))
        time.sleep(2)
        if focus() != PKG:
            break
        print("swipe right: still home after attempt", attempt + 1, flush=True)
        home()
        time.sleep(2)
    check("gestures: swipe right opens the calendar", focus() != PKG, focus())
    shot("after_swipe_right")
    home()


def app_control():
    """Pause, limit, lock, focus and schedules; then a few wallpapers on that calm home."""
    nodes = go_home()
    # ------------------------------------------------------------ app control: pause, limit, lock, focus, schedules
    # The swipe to the right just before can leave Google's sign-in on top, a few seconds late
    for _ in range(6):
        time.sleep(3)
        home()
        nodes, _raw = dump()
        if focus() == PKG and find(nodes, rid="clock"):
            break
        back()
    control_app = None
    for label in ("YouTube", "Fotos", "Gmail", "Maps"):
        if drawer_to(label):
            control_app = label
            break
    if not control_app:
        shot("control_no_app")
    check("control: an app to restrict is in the list", control_app, str(control_app))
    if control_app:
        n = drawer_to(control_app)
        long_press(n)
        nodes = shot("control_app_menu")
        check("control: the app menu offers Restricciones…", find(nodes, text="Restricciones…"))
        tap_text(nodes, "Restricciones…")
        time.sleep(1.5)
        nodes = shot("control_app_sheet")
        check("control: the sheet is about that app", find(nodes, text=f"Restricciones de {control_app}"))
        check("control: pause, limit, lock, schedules and focus rows",
              all(find(nodes, text=t) for t in ("Pausa antes de abrir", "Límite diario", "Pedir huella o PIN",
                                                 "Bloquear en horarios", "Permitida en concentración")))
        # Tightening a rule needs no wait
        tap_text(nodes, "Pausa antes de abrir")
        time.sleep(1)
        nodes = shot("control_pause_choices")
        check("control: the pause offers 10, 30 and 60 s", all(find(nodes, text=t) for t in ("Sin pausa", "10 s", "30 s", "60 s")))
        tap_text(nodes, "10 s")
        time.sleep(1)
        nodes, _raw = dump()
        check("control: a 10 s pause is set at once", find(nodes, text="10 s") and not find(nodes, text="Espera un momento"))
        tap_text(nodes, "Cerrar")
        home()

        # Opening it: the breathing screen, and the app stays closed until the countdown ends
        n = drawer_to(control_app)
        tap(n)
        time.sleep(1.5)
        nodes = shot("gate_pause")
        open_btn = find(nodes, text="Abrir")
        check("gate: the pause screen comes up instead of the app",
              find(nodes, text="Respira. ¿De verdad quieres abrirla?") and focus() == PKG, focus())
        check("gate: Abrir waits for the countdown", open_btn and open_btn.get("enabled") == "false", str(open_btn))
        check("gate: Mejor no is there", find(nodes, text="Mejor no"))
        check("gate: today's opens are shown", find(nodes, contains="Hoy:"))
        check("gate: the countdown is spoken", find(nodes, contains="segundos"))
        edges = [pixel(last_shot("gate_pause"), W * 0.1, y) for y in (4, H - 5)]
        check("gate: the pause fills the screen from edge to edge",
              all(max(abs(a - b) for a, b in zip(p, (0x10, 0x11, 0x14))) <= 4 for p in edges), str(edges))
        tap_text(nodes, "Mejor no")
        time.sleep(1.5)
        nodes = shot("gate_better_not")
        check("gate: Mejor no goes back home, the app stays closed",
              find(nodes, rid="clock") and not find(nodes, text="Mejor no") and focus() == PKG, focus())

        n = drawer_to(control_app)
        tap(n)
        time.sleep(12)
        nodes = shot("gate_ready")
        open_btn = find(nodes, text="Abrir")
        check("gate: after the countdown Abrir can be pressed", open_btn and open_btn.get("enabled") == "true", str(open_btn))
        if open_btn:
            tap(open_btn)
            time.sleep(3)
        check("gate: Abrir opens the app", focus() != PKG, focus())
        home()

        # A backup that would loosen the rules waits like any other change
        if check("backup rules: saved with a 10 s pause", personalize_open("Exportar ajustes") and focus() != PKG, focus()):
            time.sleep(1.5)
            tap_text(dump()[0], "Guardar", "GUARDAR", "Save", "SAVE")
            time.sleep(2)
            home()
            long_press(drawer_to(control_app))
            tap_text(dump()[0], "Restricciones…")
            time.sleep(1.5)
            tap_text(dump()[0], "Pausa antes de abrir")
            time.sleep(1)
            tap_text(dump()[0], "30 s")
            time.sleep(1)
            check("backup rules: the pause is now 30 s", find(dump()[0], text="30 s"))
            home()
            if personalize_open("Importar ajustes"):
                time.sleep(1.5)
                item = next((x for x in dump()[0] if x.get("text", "").startswith("olauncher-")), None)
                if check("backup rules: the file is offered", item is not None):
                    tap(item)
                    time.sleep(2.5)
                    nodes = shot("backup_rules_wait")
                    ok_btn = find(nodes, text="Confirmar")
                    check("backup rules: reading it back asks to wait", find(nodes, text="Espera un momento")
                          and find(nodes, contains="restaurar una copia") and ok_btn and ok_btn.get("enabled") == "false")
                    tap((W // 2, int(H * 0.06)))
                    check("backup rules: a tap outside does not lose the wait", find(dump()[0], text="Espera un momento"))
                    time.sleep(60)
                    tap_text(dump()[0], "Confirmar")
                    time.sleep(4)
            home()
            long_press(drawer_to(control_app))
            tap_text(dump()[0], "Restricciones…")
            time.sleep(1.5)
            nodes, _raw = dump()
            check("backup rules: after the wait the saved pause is back", find(nodes, text="10 s"),
                  str([x["text"] for x in nodes if x.get("text")][:12]))
            home()

        # Loosening it waits a minute first
        n = drawer_to(control_app)
        long_press(n)
        nodes, _raw = dump()
        tap_text(nodes, "Restricciones…")
        time.sleep(1.5)
        nodes, _raw = dump()
        tap_text(nodes, "Pausa antes de abrir")
        time.sleep(1)
        nodes, _raw = dump()
        tap_text(nodes, "Sin pausa")
        time.sleep(1.5)
        nodes = shot("protect_wait")
        ok_btn = find(nodes, text="Confirmar")
        check("protect: removing the pause asks to wait", find(nodes, text="Espera un momento"))
        check("protect: Confirmar waits for the countdown", ok_btn and ok_btn.get("enabled") == "false", str(ok_btn))
        tap_text(nodes, "Cancelar")
        time.sleep(1)
        nodes, _raw = dump()
        check("protect: cancelling keeps the pause", find(nodes, text="10 s"))
        tap_text(nodes, "Pausa antes de abrir")
        time.sleep(1)
        nodes, _raw = dump()
        tap_text(nodes, "Sin pausa")
        time.sleep(62)
        nodes = shot("protect_ready")
        ok_btn = find(nodes, text="Confirmar")
        check("protect: after a minute Confirmar can be pressed", ok_btn and ok_btn.get("enabled") == "true", str(ok_btn))
        if ok_btn:
            tap(ok_btn)
            time.sleep(1.5)
        nodes, _raw = dump()
        check("protect: then the pause is gone", find(nodes, text="Sin pausa") and not find(nodes, text="10 s"))

        # The phone's own lock: a PIN on the emulator, asked by Android before the app opens
        sh("locksettings set-pin 1234")
        time.sleep(1)
        nodes, _raw = dump()
        tap_text(nodes, "Pedir huella o PIN")
        time.sleep(1)
        nodes, _raw = dump()
        lock_row = find(nodes, contains="Pedir huella o PIN")
        check("lock: turned on for the app", lock_row and "Sí" in lock_row.get("content-desc", ""), str(lock_row and lock_row.get("content-desc")))
        tap_text(nodes, "Cerrar")
        home()
        n = drawer_to(control_app)
        tap(n)
        time.sleep(3)
        nodes = shot("lock_prompt")
        check("lock: Android asks for the PIN before it opens",
              focus() != control_app and (find(nodes, contains=f"Abrir {control_app}") or find(nodes, contains="PIN")),
              str([x.get("text") for x in nodes if x.get("text")][:12]))
        sh("input text 1234")
        sh("input keyevent 66")
        time.sleep(3)
        check("lock: the right PIN opens the app", focus() not in (PKG, "com.android.systemui"), focus())
        home()
        sh("locksettings clear --old 1234")
        time.sleep(1)

        # Daily limit: with usage access, the list shows what is left of today's minutes
        sh(f"appops set {PKG} GET_USAGE_STATS allow")
        time.sleep(1)
        n = drawer_to(control_app)
        long_press(n)
        nodes, _raw = dump()
        tap_text(nodes, "Restricciones…")
        time.sleep(2)
        nodes, _raw = dump()
        tap_text(nodes, "Límite diario")
        time.sleep(1)
        nodes = shot("limit_choices")
        check("limit: 15 min to 2 h a day", all(find(nodes, text=t) for t in ("Sin límite", "15 min", "30 min", "1 h", "2 h")))
        tap_text(nodes, "30 min")
        time.sleep(2.5)
        nodes = shot("limit_set")
        check("limit: set, with today's time and what is left", find(nodes, contains="quedan"))
        tap_text(nodes, "Bloquear en horarios")
        time.sleep(1)
        tap_text(dump()[0], "Cerrar")
        home()
        open_drawer()
        found = None
        for _ in range(12):
            nodes, _raw = dump()
            found = next((x for x in nodes if x.get("resource-id", "").endswith("/appTitle")
                          and x.get("text", "").startswith(control_app) and "quedan" in x.get("text", "")), None)
            if found:
                break
            drawer_scroll(nodes)
        shot("limit_in_list")
        check("limit: the app list shows the minutes left", found, str(found and found.get("text")))
        if found:
            tap(found)
            time.sleep(3)
            check("limit: under the limit it opens without a gate", focus() != PKG, focus())
        home()

        # Without usage access the limit counts nothing: it says so, once a day, and does not get in the way
        sh(f"appops set {PKG} GET_USAGE_STATS ignore")
        time.sleep(1)
        n = drawer_starting(control_app)
        if n:
            tap(n)
            time.sleep(2.5)
        nodes = shot("limit_not_counted")
        open_btn = find(nodes, text="Abrir")
        check("limit: without usage access it says it cannot count", find(nodes, contains="falta el acceso al uso")
              and find(nodes, text="Dar acceso") and open_btn and open_btn.get("enabled") == "true")
        if open_btn:
            tap(open_btn)
            time.sleep(3)
        check("limit: and opens the app", focus() != PKG, focus())
        home()
        n = drawer_starting(control_app)
        if n:
            tap(n)
            time.sleep(3)
        check("limit: said once, not every time", focus() != PKG, focus())
        home()
        if check("limit: app control opens from Settings", personalize_open("Pausas, límites y horarios")):
            nodes = shot("limits_off_warning")
            check("limit: app control warns that limits are not counting", find(nodes, text="Tus límites no están contando"))
        home()
        sh(f"appops set {PKG} GET_USAGE_STATS allow")
        time.sleep(1)

        # Focus: from the home menu; only the allowed apps open, the rest ask to wait
        if check("focus: the home menu starts focus", home_menu("Empezar concentración")):
            time.sleep(1)
            nodes = shot("focus_how_long")
            check("focus: 25, 50 or 90 minutes", all(find(nodes, text=t) for t in ("25 min", "50 min", "1 h 30 min")))
            tap_text(nodes, "25 min")
            time.sleep(2)
            home()
            nodes = shot("focus_home")
            status = find(nodes, rid="homeFocus")
            check("focus: home shows what is left", status and "Concentración" in status.get("text", ""), str(status and status.get("text")))
            open_drawer()
            nodes, _raw = dump()
            n = next((x for x in nodes if x.get("resource-id", "").endswith("/appTitle")
                      and x.get("text", "").startswith(control_app)), None) or drawer_to(control_app)
            if n is None:
                for _ in range(12):
                    drawer_scroll(nodes)
                    nodes, _raw = dump()
                    n = next((x for x in nodes if x.get("resource-id", "").endswith("/appTitle")
                              and x.get("text", "").startswith(control_app)), None)
                    if n:
                        break
            if n:
                tap(n)
                time.sleep(2)
            nodes = shot("focus_blocked")
            anyway = find(nodes, text="Abrir igualmente")
            check("focus: a distracting app is held back", find(nodes, contains="modo concentración") and focus() == PKG, focus())
            check("focus: Abrir igualmente waits", anyway and anyway.get("enabled") == "false", str(anyway))
            tap_text(nodes, "Volver")
            time.sleep(1)
            n = drawer_to("Reloj") or drawer_to("Clock")
            if n:
                tap(n)
                time.sleep(3)
                check("focus: an allowed app (the clock) opens", focus() != PKG, focus())
            home()
            nodes, _raw = dump()
            status = find(nodes, rid="homeFocus")
            if status:
                tap(status)
                time.sleep(1.5)
            nodes = shot("control_sheet")
            check("control: the sheet lists focus, schedules, the app and protection",
                  all(find(nodes, text=t) for t in ("Modo concentración", "Apps permitidas", "Añadir horario")))
            tap_text(nodes, "Modo concentración")
            time.sleep(1.5)
            nodes, _raw = dump()
            check("focus: ending it early asks to wait", find(nodes, text="Espera un momento"))
            time.sleep(62)
            nodes, _raw = dump()
            tap_text(nodes, "Confirmar")
            time.sleep(1.5)
            # A schedule: name, days, from and to
            nodes, _raw = dump()
            for _ in range(4):
                if find(nodes, text="Añadir horario"):
                    break
                swipe(W // 2, int(H * 0.62), W // 2, int(H * 0.40), 400)
                nodes, _raw = dump()
            tap_text(nodes, "Añadir horario")
            time.sleep(1.5)
            nodes = shot("schedule_editor")
            check("schedule: the editor has days, from, to and strict",
                  all(find(nodes, text=t) for t in ("Desde", "Hasta", "Estricto")) and find(nodes, contains="lunes"))
            field = find(nodes, cls="EditText")
            if field:
                tap(field)
                sh("input text Trabajo")
                time.sleep(0.5)
                if keyboard_shown():
                    back()
            tap((W // 2, int(H * 0.06)))
            check("schedule: a tap outside does not close the editor", find(dump()[0], text="Estricto"))
            back()
            nodes = shot("schedule_discard")
            check("schedule: going back asks before losing the changes", find(nodes, text="¿Descartar los cambios?"))
            tap_text(nodes, "Seguir editando")
            time.sleep(1)
            sh("input keyevent KEYCODE_HOME")
            time.sleep(1.5)
            nodes, _raw = dump()
            check("schedule: the home button does not lose it either", find(nodes, text="Estricto") and find(nodes, text="Trabajo"))
            tap_text(nodes, "Guardar")
            time.sleep(1.5)
            nodes = shot("schedule_saved")
            check("schedule: saved and listed with its days and hours",
                  find(nodes, text="Trabajo") and find(nodes, contains="De lunes a viernes"))
            check("schedule: it blocks the marked app", find(nodes, contains="Bloquea 1 app"))
            back()
        home()
        nodes = shot("focus_ended")
        status = find(nodes, rid="homeFocus")
        # The new schedule (weekdays 9:00-14:00) may be on right now: then home shows it instead
        check("focus: ended, home no longer shows it", not status or "Concentración" not in status.get("text", ""),
              str(status and status.get("text")))

    for name in ("Órbita", "Duna", "Medianoche"):
        if not home_menu("Fondo de pantalla", "Wallpaper"):
            break
        time.sleep(2)
        cell = None
        for _ in range(5):
            nodes, _raw = dump()
            cell = next((n for n in nodes if n.get("content-desc", "") == "Fondo " + name
                         and n["box"][3] - n["box"][1] > 150 and n["box"][3] < H * 0.93), None)
            if cell:
                break
            swipe(W // 2, int(H * 0.7), W // 2, int(H * 0.45), 500)
        if not cell:
            back()
            continue
        tap(cell)
        time.sleep(5)
        home()
        time.sleep(1.5)
        shot("calm_" + name)


PARTS = {
    "list": (app_list, home_favourites, undo_and_hidden),
    "widgets": (four_favourites, widgets, calm_home),
    "agenda": (four_favourites, agenda, home_options),
    "looks": (four_favourites, agenda_on, looks),
    "sizes": (four_favourites, agenda_on, text_sizes),
    "settings": (four_favourites, settings_sheet, list_and_system),
    "habits": (four_favourites, open_some_apps, recents_backup_gestures, gesture_settings),
    "control": (four_favourites, app_control),
}


def main():
    share = re.fullmatch(r"wallpapers-(\d+)of(\d+)", PART)
    if not share and PART != "all" and PART not in PARTS:
        sys.exit(f"no such part: {PART}")
    started = time.time()
    set_up()
    steps = [lambda: wallpapers_only(int(share[1]), int(share[2]))] if share else \
        [f for name, group in PARTS.items() if PART in ("all", name) for f in group] + \
        ([lambda: wallpapers_only(1, 1)] if PART == "all" else [])
    for step in steps:
        at = time.time()
        try:
            step()
        except Exception:
            # One step that breaks must not hide the rest of the part, nor pass unseen
            check(f"the test itself ran to the end: {getattr(step, '__name__', 'step')}", False, traceback.format_exc())
        print(f"TIME  {getattr(step, '__name__', 'step')}: {time.time() - at:.0f} s", flush=True)
    home()
    shot("home_final")
    try:
        finish()
    except Exception:
        # Without its totals a part would look as if nothing had failed in it
        print("FAIL  the end of the run broke\n" + traceback.format_exc(), flush=True)
    print(f"TIME  {PART}: {time.time() - started:.0f} s", flush=True)


if __name__ == "__main__":
    if os.environ.get("PROBE_BEFORE"):
        probe_before()
    else:
        main()
