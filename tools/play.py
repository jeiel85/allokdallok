"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
Which cell wants which colour, and what is painted, is read from what the game tells a screen reader; the cells are then painted by touch, tap by tap and stroke by stroke.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.allokdallok.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="picture" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "한 칸 칠해 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="picture" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.allokdallok.ui.MainActivity"); began = time.time()
    while "번째 그림" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
_start = start
def start(n=None):
    """Starts the game and finds its two buttons where the screen says they are."""
    global bulb, again
    _start(n); xml = screen(); bulb = find(BULB, xml) or bulb; again = find("하나 되돌리기", xml) or again
def mid(k, i): return ((int(k[i]) + int(k[i + 2])) / 2, (int(k[i + 1]) + int(k[i + 3])) / 2)
def picture(xml=None):
    """The picture as the screen tells it: how wide and tall it is, for every cell to paint (by its place in the rows) the number of its colour, whether it is painted and where its middle is,
    and the colours to choose from: the cells each has left, whether the brush carries it, and where to tap it. None once the picture is finished, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 그림, 가로 (\d+)칸 세로 (\d+)칸, 칸 (\d+)개 가운데 (\d+)개를 칠했어요"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m: return None
    seen = [(int(k[1]) - 1, int(k[2]) - 1, int(k[3]), k[4] == "칠함", mid(k, 5)) for k in re.finditer(r'content-desc="(\d+)행 (\d+)열, (\d+)번 색, (칠함|아직)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)]
    chips = {int(k[1]): {"left": int(k[2] or 0), "on": bool(k[3]), "at": mid(k, 4)} for k in re.finditer(r'content-desc="(\d+)번 색, (?:(\d+)칸 남음|다 칠함)(, 고름)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)}
    wide, tall = int(m[1]), int(m[2])
    if len(seen) != int(m[3]) or sum(1 for s in seen if s[3]) != int(m[4]) or not chips or any(r >= tall or c >= wide for r, c, *_ in seen): return None
    return {"wide": wide, "tall": tall, "cells": {r * wide + c: {"n": n, "done": d, "at": at, "row": r} for r, c, n, d, at in seen}, "chips": chips, "painted": int(m[4]), "sheet": tuple(int(m[i]) for i in (5, 6, 7, 8))}
def read(what, side=None, counts=None):
    p = wait(picture, 10)
    if p is None:
        # What the screen did tell is said and kept, so that a failure here can be told apart: no sheet, cells missing, or no colours.
        xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print(f"{what}: the screen told {len(xml)} characters, the sheet as {re.findall(r'content-desc=.(\d+번째 그림[^>]{0,60})', xml)[:2]}, {len(re.findall(r'행 \d+열, \d+번 색', xml))} cells and {len(re.findall(r'번 색, (?:\d+칸 남음|다 칠함)', xml))} colours", flush=True)
    check(p is not None, f"{what}: the game tells a screen reader every cell, the number of its colour and the colours to choose from")
    if side: check((p["wide"], p["tall"]) == (side, side), f"{what} is {side} cells each way")
    # Every cell lies where its row and column say, on a grid over the sheet the screen tells of.
    l, t, r, b = p["sheet"]; cw, ch = (r - l) / p["wide"], (b - t) / p["tall"]; far = max(max(abs(c["at"][0] - (l + (i % p["wide"] + .5) * cw)), abs(c["at"][1] - (t + (i // p["wide"] + .5) * ch))) for i, c in p["cells"].items())
    if far > 3: print(f"{what}: the sheet is told at {p['sheet']}, and a cell lies {far:.0f} px from where that would put it", flush=True)
    mine = {k: sum(1 for c in p["cells"].values() if c["n"] == k and not c["done"]) for k in p["chips"]}
    check(mine == {k: v["left"] for k, v in p["chips"].items()} and set(c["n"] for c in p["cells"].values()) <= set(p["chips"]) and sum(1 for v in p["chips"].values() if v["on"]) == 1, f"{what}: every colour is told with the cells it has left ({mine}), and the brush carries one of them")
    if counts: check({k: sum(1 for c in p["cells"].values() if c["n"] == k) for k in p["chips"]} == counts, f"{what} has the cells it was drawn with: {counts}")
    return p
def chosen(p): return next(k for k, v in p["chips"].items() if v["on"])
def of(p, k, done=False): return [i for i in sorted(p["cells"]) if p["cells"][i]["n"] == k and p["cells"][i]["done"] == done]
def strokes(): return [[int(c) for c in s.split(".")] for s in steps()]
def finished(): return "다음 그림으로" in screen()
def choose(p, k, what):
    """Takes colour k up, where the brush does not carry it already."""
    if not p["chips"][k]["on"]: press(p["chips"][k]["at"], lambda: (lambda q: q is not None and q["chips"][k]["on"])(picture()), f"{what}: a tap on colour {k} took it up", 8)
def sweep(p, k):
    """Paints what is left of colour k row by row: one stroke from the first such cell of a row to its last. Gives the strokes made, as the cells each should have painted."""
    made = []
    for r in range(p["tall"]):
        row = [i for i in of(p, k) if p["cells"][i]["row"] == r]
        if not row: continue
        if len(row) == 1: tap(p["cells"][row[0]]["at"])
        else: drag(p["cells"][row[0]]["at"], p["cells"][row[-1]]["at"], 300)
        made.append(row)
    return made
def start_with(n, log):
    """Starts picture n with a save written here, as if it had been painted that far."""
    global bulb, again
    sh(f"am force-stop {PKG}")
    xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="picture" value="{n}" /><string name="log">{log}</string></map>'
    subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.allokdallok.ui.MainActivity"); began = time.time()
    while "번째 그림" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); x = screen(); bulb = find(BULB, x) or bulb; again = find("하나 되돌리기", x) or again

settle(); start()
shot("1-start")
p = read("picture 1", 9, {1: 43, 2: 3}); check(chosen(p) == 1 and p["painted"] == 0, "nothing is painted yet, and the brush carries colour 1")
# A tap paints a cell of the colour the brush carries.
a = of(p, 1)[0]; tap(p["cells"][a]["at"]); check(lambda: strokes() == [[a]], "a tap on a cell numbered 1 painted it, and that was written down", 10)
p = read("picture 1 after a tap"); check(p["cells"][a]["done"] and p["chips"][1]["left"] == 42 and p["painted"] == 1, "the cell is told as painted, and colour 1 has a cell less to go")
# A tap on a cell of another colour paints nothing, and takes that colour up; the next tap paints.
b = of(p, 2)[0]; tap(p["cells"][b]["at"]); time.sleep(.8); q = read("picture 1 after a tap on a 2")
check(strokes() == [[a]] and not q["cells"][b]["done"] and chosen(q) == 2, "a tap on a cell numbered 2 painted nothing, and the brush took colour 2 up")
tap(p["cells"][b]["at"]); check(lambda: strokes() == [[a], [b]], "a second tap painted it", 10)
p = read("picture 1 with two cells painted"); choose(p, 1, "picture 1"); shot("2-painting")
# A stroke along a row paints the cells of the brush's colour in it, and no others, and is written down as one.
row = next(r for r in range(p["tall"]) if any(p["cells"][i]["row"] == r for i in of(p, 2)) and len([i for i in of(p, 1) if p["cells"][i]["row"] == r]) >= 3)
ones = [i for i in of(p, 1) if p["cells"][i]["row"] == row]; twos = [i for i in of(p, 2) if p["cells"][i]["row"] == row]
whole = sorted(i for i in p["cells"] if p["cells"][i]["row"] == row); drag(p["cells"][whole[0]]["at"], p["cells"][whole[-1]]["at"], 320)
check(lambda: strokes() == [[a], [b], ones], f"a stroke along row {row + 1} painted its {len(ones)} cells numbered 1, left to right, as one stroke", 10)
p = read("picture 1 after a stroke"); check(all(p["cells"][i]["done"] for i in ones) and not any(p["cells"][i]["done"] for i in twos), f"and left its {len(twos)} cells numbered 2 as they were")
shot("3-stroke")
press(again, lambda: strokes() == [[a], [b]], "the button took the stroke back"); p = read("picture 1 after undo"); check(not any(p["cells"][i]["done"] for i in ones) and p["painted"] == 2, "and all its cells are to be painted again")
kept = steps(); start(); check(lambda: steps() == kept, "what was painted is still there after a restart", 10)
p = read("picture 1 after a restart"); check(p["cells"][a]["done"] and p["cells"][b]["done"] and p["painted"] == 2, "and the screen shows it")
# The rest of the picture, colour by colour, a stroke a row.
choose(p, 1, "picture 1"); made = sweep(p, 1); check(lambda: strokes() == [[a], [b]] + made, f"{len(made)} strokes painted the rest of colour 1, each the cells of its row", 12)
p = read("picture 1 with colour 1 used up"); check(p["chips"][1]["left"] == 0 and chosen(p) == 2, "colour 1 is told as used up, and the brush went on to colour 2 by itself")
made2 = sweep(p, 2); check(finished, "with colour 2 painted too the picture is finished", 12)
xml = screen(); done = [c for s in strokes() for c in s]
check("하트" in xml and "다 칠했어요" in xml and sorted(done) == sorted(p["cells"]) and len(done) == 46, "the game names the picture, a heart, and every one of its 46 cells was written down once")
time.sleep(2.5); shot("4-done")
tap(find("다음 그림으로")); time.sleep(1.5); check(lambda: number() == 2 and steps() == [], "the next picture came")

for number_, side, counts in ((6, 11, {1: 29, 2: 33, 3: 8, 4: 4, 5: 8}), (15, 13, {1: 72, 2: 22, 3: 4, 4: 14}), (22, 13, {1: 134, 2: 30, 3: 5}), (31, 13, None), (47, 13, None)):
    start(number_); p = read(f"picture {number_}", side, counts)
    if counts is None:
        w = p["wide"]; n = lambda r, c: p["cells"][r * w + c]["n"]
        check(len(p["cells"]) == w * w and len(p["chips"]) in (4, 5) and all(n(r, c) == n(r, w - 1 - c) == n(w - 1 - r, c) == n(c, r) for r in range(w) for c in range(w)), f"picture {number_} is a pattern: no cell bare, {len(p['chips'])} colours, alike in every quarter and across the slant")
    # The bulb paints the next cell of the brush's colour, row by row, each a stroke of its own.
    k = chosen(p); two = of(p, k)[:2]
    for i in range(2): press(bulb, lambda: len(steps()) > i, f"picture {number_}: the bulb painted cell {i + 1}", 10)
    check(lambda: strokes() == [[two[0]], [two[1]]], f"picture {number_}: the bulb painted the first two cells numbered {k}, row by row", 8)
    # A stroke down the middle column paints what it carries there.
    p = read(f"picture {number_} after the bulb"); k = chosen(p); col = [i for i in of(p, k) if i % p["wide"] == p["wide"] // 2]; column = sorted(i for i in p["cells"] if i % p["wide"] == p["wide"] // 2)
    if len(column) >= 2 and col:
        drag(p["cells"][column[0]]["at"], p["cells"][column[-1]]["at"], 320); check(lambda: strokes()[2:] == [col], f"picture {number_}: a stroke down the middle column painted its {len(col)} cells numbered {k}, top to bottom", 10)
    shot(f"picture-{number_:02d}")
# A save written here is taken up, and the bulb alone finishes the picture from there.
start(3); p = read("picture 3", 9, {1: 30, 2: 9, 3: 11, 4: 3}); every = sorted(p["cells"]); most = every[:-3]
start_with(3, ".".join(map(str, most))); p = read("picture 3 with all but three cells painted")
check(p["painted"] == len(most) and all(p["cells"][i]["done"] == (i in most) for i in every), "the picture came up painted as the save said")
for i in range(3): press(bulb, lambda: len(steps()) > i + 1 or finished(), f"the bulb painted one of the last three cells ({i + 1})", 10)
check(lambda: finished() and "버섯" in screen(), "the bulb alone finished the picture, a mushroom", 12); check(sorted(c for s in strokes()[1:] for c in s) == every[-3:] and len(strokes()) == 4, "three strokes of one cell each were written down after the save")
time.sleep(2.5); shot("picture-03-done")
start(18); tap(find("칠한 그림 보기")); time.sleep(6); shot("5-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(27); shot(f"size-{size}")
    if size == "2400x1080":
        # On its side the picture stands to the left: a cell is still painted where it is tapped.
        p = read("picture 27 on a phone on its side", 13); c = of(p, chosen(p))[0]; tap(p["cells"][c]["at"]); check(lambda: strokes() == [[c]], "on its side a tap painted the cell it was on", 10); shot("size-2400x1080-painted")
    sw, shh = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * sw, y * shh))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 40 --pct-motion 50 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Allokdallok:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.allokdallok/.ui.MainActivity")
check(lambda: "com.jeiel85.allokdallok/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("6-release")
