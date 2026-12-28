"""Opens every page of the app on an emulator, takes pictures, and fails if anything crashes."""
import glob, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT = glob.glob(sys.argv[1])[0], sys.argv[2]
TABLET = sys.argv[3:] == ["tablet"]
PKG = "io.github.andreiculeva.phonoscope"
SECTIONS = "BATTERY HEAT PROCESSOR MEMORY STORAGE NETWORK MOBILE SENSORS DISPLAY CAMERA SOUND BLUETOOTH LOCATION SYSTEM".split()
os.makedirs(OUT, exist_ok=True)
shots = 0
problems = []

def adb(*a, check=True, binary=False, timeout=120):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    if check and r.returncode: raise RuntimeError(f"adb {' '.join(a)}: {r.stderr.decode()}{r.stdout.decode()}")
    return r.stdout if binary else r.stdout.decode(errors="replace")

def sh(cmd, **k): return adb("shell", cmd, **k)

def shot(name):
    global shots
    shots += 1
    open(f"{OUT}/{shots:02d}-{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))
    print("shot", name, flush=True)

def nodes():
    for _ in range(6):
        sh("rm -f /sdcard/ui.xml", check=False); sh("uiautomator dump /sdcard/ui.xml", check=False)
        x = sh("cat /sdcard/ui.xml", check=False)
        if x.startswith("<?xml"):
            all_ = list(ET.fromstring(x).iter("node"))
            wait = next((n for n in all_ if n.get("text") == "Wait"), None)
            if wait is not None: tap_node(wait); time.sleep(3); continue
            return all_
        time.sleep(1)
    return []

def texts(): return [t for n in nodes() for t in (n.get("text"), n.get("content-desc")) if t]

def tap_node(n):
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    sh(f"input tap {(a + c) // 2} {(b + d) // 2}")

def tap(text):
    for _ in range(10):
        n = next((n for n in nodes() if text in (n.get("text"), n.get("content-desc"))), None)
        if n is not None: tap_node(n); time.sleep(1.5); return
        time.sleep(1)
    shot("missing"); raise RuntimeError(f"'{text}' is not on screen: {texts()}")

def swipe(up=True): sh(f"input swipe 540 {1900 if up else 700} 540 {700 if up else 1900} 350"); time.sleep(1)

def go(route, wait=4):
    sh(f"am start -W -n {PKG}/.MainActivity --es route {route}"); time.sleep(wait)

def fresh(route=None, wait=6):
    sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity" + (f" --es route {route}" if route else "")); time.sleep(wait)

def expect(*words):
    seen = "\n".join(texts())
    for w in words:
        if w not in seen: problems.append(f"'{w}' was expected on this page:\n{seen}"); shot("unexpected")

def still(where):
    """Values change, their places must not."""
    def places(): return {n.get("content-desc").split(":")[0]: n.get("bounds") for n in nodes() if ":" in n.get("content-desc", "")}
    first = places()
    for _ in range(3):
        time.sleep(2)
        for k, b in places().items():
            if k in first and first[k] != b: problems.append(f"{where}: '{k}' moved from {first[k]} to {b}")
    print("still:", where, len(first), "readings", flush=True)

def healthy(where):
    log = adb("logcat", "-d", "-b", "crash", check=False)
    if PKG in log: open(f"{OUT}/crash.txt", "w").write(log); raise RuntimeError(f"crashed at {where}:\n{log[-4000:]}")
    if not sh(f"pidof {PKG}", check=False).strip(): raise RuntimeError(f"not running at {where}")

def page(name, scrolls=0):
    shot(name)
    for k in range(scrolls): swipe(); shot(f"{name}-{k + 2}")
    healthy(name)

def phone():
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(25)
    expect("Phonoscope", "Discharging", "Measured", "Processor", "Storage"); still("home"); page("home", 1)

    for s in SECTIONS:
        fresh(f"section:{s}", 9)
        if s in ("BATTERY", "PROCESSOR", "NETWORK", "SENSORS", "DISPLAY"): still(s)
        page(s.lower(), 2 if s in ("BATTERY", "PROCESSOR", "SENSORS", "SYSTEM", "CAMERA") else 1)

    # A reading opens and explains itself
    fresh("section:BATTERY", 12); tap(next(t for t in texts() if t.startswith("Voltage"))); page("battery-open")

    fresh("section:BATTERY", 40); tap(next(t for t in texts() if t.startswith("Temperature"))); time.sleep(2); page("battery-temperature")

    # The unlock, the way a computer does it
    fresh("unlock"); page("unlock", 1)
    for p in ("DUMP", "BATTERY_STATS", "PACKAGE_USAGE_STATS"): sh(f"pm grant {PKG} android.permission.{p}")
    time.sleep(3); go("unlock", 2); page("unlocked"); expect("Unlocked")
    fresh("section:HEAT", 10); page("heat-unlocked", 1)
    fresh("section:BATTERY", 14); page("battery-unlocked", 2)

    # Every permission, as if allowed
    for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "READ_PHONE_STATE", "BLUETOOTH_CONNECT", "ACTIVITY_RECOGNITION", "POST_NOTIFICATIONS"): sh(f"pm grant {PKG} android.permission.{p}", check=False)
    for s in ("NETWORK", "MOBILE", "LOCATION", "BLUETOOTH"): fresh(f"section:{s}", 7); page(f"{s.lower()}-allowed", 1)

    fresh("search", 8); sh("input text temp"); time.sleep(4); page("search")
    fresh("settings"); page("settings")
    tap("Live readings in a notification"); time.sleep(6)
    sh("cmd statusbar expand-notifications"); time.sleep(3); page("notification"); sh("cmd statusbar collapse"); time.sleep(1)
    swipe(); page("settings-2")

    # An ill phone, in the dark, plugged in
    sh("cmd uimode night yes", check=False)
    sh("dumpsys battery reset; dumpsys battery set ac 1; dumpsys battery set status 2; dumpsys battery set level 12; dumpsys battery set temp 463", check=False)
    fresh(None, 20); expect("The battery is hot", "Charging"); page("dark-hot", 2)
    fresh("section:HEAT", 8); page("dark-heat")

    # Large text, and Italian
    sh("dumpsys battery reset", check=False); sh("settings put system font_scale 1.3")
    sh(f"cmd locale set-app-locales {PKG} --locales it-IT", check=False)
    fresh(None, 15); page("large-italian", 1); fresh("section:BATTERY", 8); page("large-italian-battery", 1)
    sh("settings put system font_scale 1.0")

    # A big phone set to large type, the narrowest layout people really use: nothing may be cut
    sh("settings put system font_scale 1.1; wm density 504"); sh("cmd overlay enable com.android.internal.systemui.navbar.threebutton", check=False)
    time.sleep(4); sh("cmd uimode night yes", check=False)
    fresh(None, 14); still("narrow home"); page("narrow", 2)
    for x, n in (("BATTERY", 4), ("HEAT", 1), ("PROCESSOR", 2), ("SENSORS", 3), ("NETWORK", 2), ("DISPLAY", 1)): fresh(f"section:{x}", 8); page(f"narrow-{x.lower()}", n)
    fresh("search", 8); sh("input text batteria"); time.sleep(4); sh("input keyevent 4"); time.sleep(1); page("narrow-search")
    fresh("settings"); page("narrow-settings", 1)
    sh("wm density reset; settings put system font_scale 1.0"); time.sleep(3)

    # A phone that does not report its current: the speed is worked out from the percentage, and says so
    sh(f"cmd locale set-app-locales {PKG} --locales en-US", check=False); sh("cmd uimode night no", check=False)
    adb("root", check=False); time.sleep(6); adb("wait-for-device")
    d = f"/data/data/{PKG}"; sh(f"am force-stop {PKG}")
    open("power.xml", "w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><boolean name=\"blind\" value=\"true\" /></map>")
    adb("push", "power.xml", f"{d}/shared_prefs/power.xml"); sh(f"chown $(stat -c %u:%g {d}) {d}/shared_prefs/power.xml && restorecon {d}/shared_prefs/power.xml")
    sh("dumpsys battery unplug; dumpsys battery set level 64"); fresh(None, 10); page("no-current")
    for level in (63, 62, 61): sh(f"dumpsys battery set level {level}"); time.sleep(12)
    expect("Estimate"); page("estimate"); go("section:BATTERY", 3); expect("Estimate"); page("estimate-battery", 1)
    sh("dumpsys battery reset")

    # Turned on its side
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); fresh(None, 8); page("landscape")

def tablet():
    # A tablet, lying down and standing up, turned round while the app is open
    sh("cmd overlay disable com.android.internal.systemui.navbar.threebutton", check=False)
    sh("wm size 2560x1600; wm density 320"); time.sleep(6)
    fresh(None, 40); expect("Overview", "Battery", "Sensors"); still("tablet home"); page("tablet-home")
    # Every page of the list fits without scrolling
    expect("Tablet and Android")
    for x in ("BATTERY", "HEAT", "PROCESSOR", "SENSORS", "NETWORK", "SYSTEM", "CAMERA"): fresh(f"section:{x}", 14); page(f"tablet-{x.lower()}")
    tap("Memory"); time.sleep(4); page("tablet-memory")
    fresh("settings"); expect("Read the tablet every"); page("tablet-settings")
    fresh("unlock"); page("tablet-unlock"); fresh("search", 8); sh("input text temp"); time.sleep(4); sh("input keyevent 4"); time.sleep(1); page("tablet-search")
    sh("cmd uimode night yes"); sh(f"cmd locale set-app-locales {PKG} --locales it-IT", check=False); fresh(None, 45); page("tablet-home-dark")
    sh("wm size 1600x2560"); time.sleep(12); page("tablet-upright"); sh("wm size 2560x1600"); time.sleep(10); page("tablet-back")
    sh("wm size 2960x1848; wm density 320"); time.sleep(4); fresh("section:SYSTEM", 10); page("tablet-large")
    sh("wm size reset; wm density reset"); sh("cmd uimode night no"); sh(f"cmd locale set-app-locales {PKG} --locales en-US", check=False); time.sleep(4)

try:
    adb("install", "-r", APK)
    adb("logcat", "-c", check=False)
    sh("settings put system screen_off_timeout 1800000"); sh("cmd uimode night no", check=False)
    sh("dumpsys battery unplug; dumpsys battery set level 78; dumpsys battery set temp 314", check=False)

    tablet() if TABLET else phone()
except Exception as e:
    problems.append(repr(e))
    try: shot("failure"); open(f"{OUT}/logcat.txt", "w").write(adb("logcat", "-d", "-t", "3000", check=False))
    except Exception as x: print("no last picture:", x)

if problems:
    print("\n\n".join(problems)); open(f"{OUT}/problems.txt", "w").write("\n\n".join(problems)); sys.exit(1)
