#!/usr/bin/env python3
"""End-to-end test on a rootable emulator, with a real Shizuku server.

usage: device_test.py tile <app.apk> <shizuku.apk>
       device_test.py update <old.apk> <shizuku.apk> <expected version>
"""
import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "io.github.novicek000.shizutethering"
TILE = f"{PKG}/.tether.TetherTile"
MAIN = f"{PKG}.access.PrivilegedMain"
SHIZUKU = "moe.shizuku.privileged.api"
OUT = pathlib.Path("device-test")
# Errors that mean "this emulator has no USB port to tether over", not that the app is wrong.
NO_HARDWARE = {2, 3, 4, 5}


# Switching the USB function restarts adbd, so the connection drops now and then.
DISCONNECTED = re.compile(
    r"(?m)^(error|adb): .*(closed|offline|no devices|not found|protocol fault|unable to connect)")


def adb(*args, check=True):
    for _ in range(15):
        done = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=180)
        # A connection lost halfway through fails without a word.
        silent = check and not done.stderr.strip()
        if done.returncode == 0 or not (silent or DISCONNECTED.search(done.stderr)):
            break
        time.sleep(2)
        subprocess.run(["adb", "wait-for-device"], timeout=60)
    if check and done.returncode:
        raise AssertionError(f"adb {' '.join(args)}\n{done.stdout}{done.stderr}")
    return done.stdout + done.stderr


def shell(command, check=True):
    return adb("shell", command, check=check)


def settle():
    """Waits until adb has stayed connected for a few seconds."""
    good = 0
    while good < 4:
        good = good + 1 if "up" in adb("shell", "echo up", check=False) else 0
        time.sleep(1)


def step(text):
    print(f"== {text}", flush=True)


def expect(condition, text):
    if not condition:
        raise AssertionError(text)
    print(f"   ok: {text}", flush=True)


def wait_for(what, probe, seconds=30):
    end = time.time() + seconds
    while True:
        value = probe()
        # An XML node without children is falsy, so compare instead.
        if value not in (None, False, ""):
            print(f"   ok: {what}", flush=True)
            return value
        if time.time() > end:
            raise AssertionError(f"timed out: {what}")
        time.sleep(1)


def screenshot(name):
    OUT.mkdir(exist_ok=True)
    with open(OUT / f"{name}.png", "wb") as file:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=file, timeout=60)


def nodes():
    shell("uiautomator dump /sdcard/ui.xml", check=False)
    text = shell("cat /sdcard/ui.xml", check=False)
    try:
        return list(ET.fromstring(text[text.index("<?xml"):]).iter("node"))
    except (ValueError, ET.ParseError):
        return []


def find(pattern):
    for node in nodes():
        if any(re.search(pattern, node.get(key) or "") for key in ("text", "content-desc")):
            return node
    return None


def tap(pattern, seconds=30):
    node = wait_for(f"'{pattern}' is on screen", lambda: find(pattern), seconds)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")


def service_state():
    """The state the running service reports, or None when it is not running."""
    if "isForeground=true" not in shell(f"dumpsys activity services {PKG}/.tether.TetherService"):
        return None
    match = re.search(r"state=(.+)", shell(f"dumpsys activity service {PKG}/.tether.TetherService"))
    return match.group(1).strip() if match else ""


def status_notification():
    """Whether the notification of the running service is posted."""
    records = shell("dumpsys notification --noredact").split("NotificationRecord(")[1:]
    return any(f"pkg={PKG}" in record and "id=1 " in record for record in records)


def tile_dump():
    """What SystemUI shows on the tile. The screen itself cannot be read while it counts down."""
    dump = shell("dumpsys activity service com.android.systemui/.SystemUIService", check=False)
    return [line.strip() for line in dump.splitlines()
            if "label=USB tethering" in line and "secondaryLabel=" in line]


def tile_time():
    """Seconds left according to the tile, which shows nothing but the time."""
    for line in tile_dump():
        match = re.search(r"secondaryLabel=(\d+):(\d\d),", line)
        if match:
            return int(match.group(1)) * 60 + int(match.group(2))
    return None


def crowd_the_panel(tiles):
    """
    Android keeps only three tiles of other apps bound and rotates among the rest, so a panel
    with many of them is the hard case for a tile that counts down.
    """
    adb("install", "-r", tiles)
    names = [f"{PKG}.testtiles/tiles.Tiles\\$T{number}" for number in range(1, 6)]
    for name in names:
        shell(f"cmd statusbar add-tile {name}")
    return names


def lag_of_countdown(seconds):
    """How far the tile fell behind the clock at worst."""
    first, start, worst, seen, unbound = tile_time(), time.time(), 0, [], False
    while time.time() - start < seconds:
        current = tile_time()
        seen.append(current)
        worst = max(worst, (time.time() - start) - (first - current))
        unbound = unbound or "ServiceRecord" not in shell(
            f"dumpsys activity services {PKG}/.tether.TetherTile")
        time.sleep(0.2)
    print("   seen:", *seen)
    expect(unbound, "Android did unbind the tile meanwhile, so this was the hard case")
    return worst


def usb(connected, tethering=False):
    """Plays the cable: emulators have none, so the system never reports one itself."""
    function = "rndis" if tethering else "mtp"
    extras = f"--ez connected true --ez configured true --ez {function} true" if connected \
        else "--ez connected false --ez configured false"
    shell(f"am broadcast -a android.hardware.usb.action.USB_STATE {extras}")


def click_tile():
    """Taps with the panel open, as a person would; SystemUI may drop taps otherwise."""
    shell("cmd statusbar expand-settings")
    time.sleep(3)
    shell(f"cmd statusbar click-tile {TILE}")
    time.sleep(3)
    shell("cmd statusbar collapse")


def shizuku_runs():
    return bool(shell("pidof shizuku_server", check=False).strip())


def start_shizuku():
    step("Start Shizuku")
    folder = shell(f"pm path {SHIZUKU}").split("package:")[1].strip().rsplit("/", 1)[0]
    # Started as shell, the way it runs on a phone without root.
    print(shell(f"su 2000 {folder}/lib/x86_64/libshizuku.so"))
    wait_for("Shizuku server runs", shizuku_runs)


def allow_shizuku():
    tap(r"(?i)allow all the time|^allow$|zezw", 60)


def scroll_to_end():
    """The version is the last line, so once it shows, the button above it is fully visible."""
    def probe():
        node = find("^Version ")
        if node is None:
            shell("input swipe 300 900 300 300 300")
        return node

    wait_for("the end of the settings is on screen", probe)


def network_problem():
    """What a connection made outside the app runs into, or None when GitHub can be reached."""
    answer = shell("timeout 15 nc -w 5 -q 1 api.github.com 443 < /dev/null 2>&1", check=False)
    return answer.strip() if "nc:" in answer else None


def wait_for_network():
    """Tethering and the adbd restart can leave the emulator offline; that is not the app's doing."""
    for attempt in range(8):
        problem = network_problem()
        if problem is None:
            print("   ok: the emulator reaches GitHub", flush=True)
            return
        print(f"   the emulator is offline: {problem}", flush=True)
        if attempt in (2, 5):
            print("   reconnecting its network", flush=True)
            shell("svc wifi disable; svc data disable; sleep 3; svc wifi enable; svc data enable",
                  check=False)
        time.sleep(10)
    raise AssertionError("the emulator has no network")


def check_for_update():
    wait_for_network()
    for _ in range(6):
        scroll_to_end()
        tap("Check now")
        time.sleep(10)
        if find("Could not connect to GitHub") is None:
            return
    raise AssertionError("the app cannot reach GitHub although the emulator can")


def prepare():
    adb("wait-for-device")
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    wait_for("booted", lambda: shell("getprop sys.boot_completed").strip() == "1", 120)
    shell("settings put global window_animation_scale 0")
    # A slow emulator's launcher may "not respond" and cover the screen. Problems of this app
    # are found in the log instead, see main().
    shell("settings put global hide_error_dialogs 1")
    shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")


def privileged(user, action):
    """Runs detached, because the command itself may cut the adb connection."""
    settle()
    path = shell(f"pm path {PKG}").split("package:")[1].strip()
    log = f"/data/local/tmp/{action}-{user}.txt"
    # init kills everything in adbd's cgroup when adbd restarts, so leave that first.
    leave = "for d in /acct /dev/cg2_bpf /sys/fs/cgroup; do echo $$ > $d/cgroup.procs; done"
    shell(f"rm -f {log}; setsid sh -c '({leave}) 2>/dev/null; CLASSPATH={path} exec su {user} "
          f"/system/bin/app_process /system/bin {MAIN} {action}' > {log} 2>&1 < /dev/null &")
    output = wait_for(f"{action} as {user} answers", lambda: re.search(
        r"(?s).*RESULT (-?\d+)", shell(f"cat {log}", check=False)))
    print(output.group(0))
    return int(output.group(1))


def test_tile(app, shizuku, tiles):
    prepare()
    step("Install")
    adb("install", "-r", app)
    if int(shell("getprop ro.build.version.sdk")) >= 33:
        shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    launchers = shell("cmd package query-activities --brief -a android.intent.action.MAIN "
                      "-c android.intent.category.LAUNCHER")
    expect(PKG not in launchers, "no icon in the launcher")
    settings = shell("cmd package query-activities --brief "
                     "-a android.service.quicksettings.action.QS_TILE_PREFERENCES")
    expect(f"{PKG}/.ui.SettingsActivity" in settings, "long press on the tile opens the settings")

    step("Privileged calls reach the tethering service")
    for user in (2000, 0):
        code = privileged(user, "start")
        expect(code == 0 or code in NO_HARDWARE, f"start as {user} is permitted (code {code})")
        expect(privileged(user, "stop") == 0, f"stop as {user} works")

    settle()
    adb("install", "-r", shizuku)
    start_shizuku()

    step("The first tap asks for access")
    shell(f"cmd statusbar add-tile {TILE}")
    time.sleep(5)
    usb(connected=False)
    click_tile()
    allow_shizuku()
    wait_for("tile waits for the cable", lambda: service_state() == "Waiting for cable", 60)
    wait_for("no notification about the running service", lambda: not status_notification())
    shell("cmd statusbar expand-settings")
    first = wait_for("the tile shows the time left", tile_time, 60)
    screenshot("tile-waiting")
    expect(0 < first <= 600, f"it is within the limit ({first} s)")
    wait_for("it counts down", lambda: (tile_time() or first) < first)
    shell("cmd statusbar collapse")

    step("The time keeps running among many other tiles")
    others = crowd_the_panel(tiles)
    time.sleep(5)
    shell("cmd statusbar expand-settings")
    time.sleep(5)
    lag = lag_of_countdown(30)
    screenshot("tile-crowded")
    shell("cmd statusbar collapse")
    for tile in others:
        shell(f"cmd statusbar remove-tile {tile}")
    expect(lag < 3, f"the time never stops (at most {lag:.1f} s behind)")

    step("Survives being killed")
    old = shell(f"pidof {PKG}").strip()
    shell(f"kill -9 {old}")
    wait_for("Android starts it again",
             lambda: shell(f"pidof {PKG}", check=False).strip() not in ("", old), 60)
    wait_for("it still waits", lambda: service_state() == "Waiting for cable")
    # SystemUI reconnects to the tile later and drops taps until then.
    time.sleep(20)

    step("A second tap turns it off")
    click_tile()
    wait_for("service ended", lambda: service_state() is None)

    step("Plugging in starts tethering through Shizuku")
    click_tile()
    wait_for("waiting again", lambda: service_state() == "Waiting for cable")
    adb("logcat", "-c")
    usb(connected=True)
    wait_for("the system was asked to tether", lambda: "startTethering caller:com.android.shell"
             in adb("logcat", "-d", "-s", "TetheringManager"), 60)
    usb(connected=True, tethering=True)
    wait_for("tethering is on", lambda: service_state() == "On", 60)

    step("Unplugging waits for the cable again, plugging back in resumes")
    settle()
    if not shizuku_runs():
        print("   Shizuku went down together with adbd")
        start_shizuku()
    usb(connected=False)
    wait_for("waiting", lambda: service_state() == "Waiting for cable")
    usb(connected=True, tethering=True)
    wait_for("on again", lambda: service_state() == "On")
    expect(not status_notification(), "still no notification about the running service")

    step("A tap turns tethering off")
    adb("logcat", "-c")
    click_tile()
    wait_for("the system was asked to stop", lambda: "stopTethering caller:com.android.shell"
             in adb("logcat", "-d", "-s", "TetheringManager"), 60)
    wait_for("service ended", lambda: service_state() is None)
    settle()
    if not shizuku_runs():
        start_shizuku()

    step("Settings")
    shell(f"am start -W -n {PKG}/.ui.SettingsActivity")
    wait_for("shows that Shizuku works", lambda: find("Shizuku works"))
    screenshot("settings")
    check_for_update()
    wait_for("the update check ends", lambda: find(
        "latest version|No published version|refused the request|could not be installed"), 90)
    screenshot("settings-checked")

    step("Silent install command")
    size = pathlib.Path(app).stat().st_size
    adb("push", app, "/data/local/tmp/new.apk")
    output = shell(f"su 2000 sh -c 'cat /data/local/tmp/new.apk | pm install -r --user 0 -S {size}'")
    expect("Success" in output, "an APK from a pipe installs")


def test_update(old, shizuku, expected):
    prepare()
    adb("install", "-r", old)
    if int(shell("getprop ro.build.version.sdk")) >= 33:
        shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    adb("install", "-r", shizuku)
    start_shizuku()
    step("Allow Shizuku")
    shell(f"am start -W -n {PKG}/.ui.SettingsActivity")
    tap("^Allow access$")
    allow_shizuku()
    wait_for("shows that Shizuku works", lambda: find("Shizuku works"))
    step("Update")
    check_for_update()
    wait_for(f"version {expected} is installed", lambda: f"versionName={expected}\n"
             in shell(f"dumpsys package {PKG}"), 180)
    wait_for("the update is announced", lambda: f"Installed version {expected}"
             in shell("dumpsys notification --noredact"), 60)


def diagnose():
    """CI logs are easier to reach than artifacts, so the essentials go there."""
    print("-- on screen:")
    for node in nodes():
        words = node.get("text") or node.get("content-desc")
        if words:
            print(f"   [{node.get('package')}] {words}")
    print("-- focus:", shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'", check=False))
    print("-- service:", service_state())
    print("-- tile:", *tile_dump(), sep="\n")
    print("-- network:", network_problem() or "fine")
    print(shell("ping -c 1 -W 2 api.github.com 2>&1 | head -1", check=False))
    print(shell("dumpsys connectivity | grep -E 'Active default network|NetworkAgentInfo' | cut -c1-300",
                check=False))
    print("-- log:")
    interesting = re.compile(rf"{PKG}|TetheringManager|hizuku|AndroidRuntime|QSTile|PrivilegedMain|ShizuTethering")
    boring = re.compile("uiautomator|VM exiting|boot image|lock profiling|RuntimeInit|Shutting down VM"
                        "|NetworkFactory|installd|dex2oat|ConnectivityService")
    lines = [line for line in adb("logcat", "-d", check=False).splitlines()
             if interesting.search(line) and not boring.search(line)]
    print("\n".join(line[:300] for line in lines[-80:]))
    print(shell("tail -n 5 /data/local/tmp/*.txt", check=False))


def main():
    command, *args = sys.argv[1:]
    try:
        {"tile": test_tile, "update": test_update}[command](*args)
        print("PASSED")
    except Exception:
        screenshot("failure")
        try:
            diagnose()
        except Exception as error:
            print(f"diagnosing failed too: {error}")
        raise
    finally:
        OUT.mkdir(exist_ok=True)
        log = adb("logcat", "-d", check=False)
        (OUT / "logcat.txt").write_text(log)
        crashes = [line for line in log.splitlines() if "FATAL EXCEPTION" in line or f"Process: {PKG}" in line]
        if any(PKG in line for line in crashes):
            sys.exit("The app crashed, see logcat.txt")
        if f"ANR in {PKG}" in log:
            sys.exit("The app stopped responding, see logcat.txt")


if __name__ == "__main__":
    main()
