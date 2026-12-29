"""Black-box test of the debug preview, for a new disposable Actions emulator only."""
import json
import os
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

APP = "com.thedynamiclinker.yhwh.tenistime.preview"
MAIN = APP + "/com.thedynamiclinker.yhwh.tenistime.MainActivity"
PREFS = f"/data/user_de/0/{APP}/shared_prefs/alarms.xml"
OUT = Path("clock-ui")
SYSTEM = "com.android.systemui"


def adb(*args, data=None):
    return subprocess.check_output(["adb", "-s", serial, *args], input=data, timeout=40)


def shell(*args):
    return adb("shell", *args).decode(errors="replace").strip()


def wait(label, read, seconds=15):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            result = read()
            if result is not None and result is not False:
                return result
        except (ET.ParseError, subprocess.CalledProcessError):
            pass  # SharedPreferences writes and System UI transitions can interrupt a read.
        time.sleep(0.4)
    raise AssertionError("Timed out waiting for " + label)


def capture(name):
    (OUT / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))


def screen(name="latest"):
    xml = "/data/local/tmp/clock.xml"
    raw = adb("shell", f"rm -f {xml} && uiautomator dump {xml} >/dev/null && cat {xml}")
    (OUT / (name + ".xml")).write_bytes(raw)
    return ET.fromstring(raw)


def find(tree, pattern, package=APP):
    for node in tree.iter("node"):
        if node.get("package") == package and any(
                re.fullmatch(pattern, node.get(key, ""), re.I) for key in ("text", "content-desc")):
            return node
    return None


def tap(node):
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))


def button(pattern, name):
    node = wait(pattern, lambda: find(screen(name), pattern))
    capture(name)
    return node


def notification(action, name):
    shell("cmd", "statusbar", "expand-notifications")
    time.sleep(0.6)
    expanded = False

    def locate():
        nonlocal expanded
        tree = screen(name)
        target = find(tree, action, SYSTEM)
        if target is None and not expanded:
            # Low-priority snooze reminders may start collapsed. Expand only our row.
            for row in reversed(list(tree.iter("node"))):
                if find(row, r"(?:Snoozed until |(?:Snoozed )?alarm · ).+", SYSTEM) is None:
                    continue
                toggle = next((n for n in row.iter("node")
                               if n.get("resource-id", "").endswith("/expand_button")), None)
                if toggle is not None:
                    tap(toggle)
                    expanded = True
                    break
        return target

    node = wait("notification action " + action, locate)
    capture(name)
    tap(node)


def saved():
    xml = ET.fromstring(adb("shell", "run-as", APP, "cat", PREFS))
    scheduled = xml.find("long[@name='scheduled_at']")
    return (int(scheduled.get("value")) if scheduled is not None else 0,
            json.loads(xml.findtext("string[@name='alarms']")))


def alarm(index, minutes, snooze=0):
    return dict(id=index, hour=minutes // 60 % 24, minute=minutes % 60,
                enabled=index != 3, snoozed_until=snooze)


def seed(mode):
    shell("input", "keyevent", "WAKEUP")
    shell("wm", "dismiss-keyguard")
    shell("cmd", "statusbar", "collapse")
    shell("am", "force-stop", APP)
    now, h, m, s = map(int, shell("date", "+%s,%H,%M,%S").split(","))
    minutes = h * 60 + m
    midnight = now - minutes * 60 - s
    if mode == "home":
        times = [450, 585, 1080]
        if (minutes + 1) % 1440 in times:
            times = [480, 615, 1110]
        rows = [alarm(i, t) for i, t in enumerate(times, 1)]
        expected = None
    elif mode == "daily":
        # Exercise one genuine daily trigger at the next safe minute boundary.
        first = minutes + (1 if s < 42 else 2)
        expected = (midnight + first * 60) * 1000
        rows = [alarm(1, first), alarm(2, first + 120), alarm(3, first + 180)]
    else:
        # Other cases reuse the same AlarmManager path via an already snoozed alarm.
        expected = (now + 12) * 1000
        rows = [alarm(1, minutes + 120, expected), alarm(2, minutes + 180),
                alarm(3, minutes + 240)]
    fixture = ET.Element("map")
    ET.SubElement(fixture, "int", name="next_id", value="4")
    ET.SubElement(fixture, "string", name="alarms").text = json.dumps(rows)
    adb("shell", "-T", f"run-as {APP} sh -c 'mkdir -p {Path(PREFS).parent} && cat > {PREFS}'",
        data=ET.tostring(fixture))
    shell("am", "start", "-W", "-n", MAIN)
    if expected is not None:
        wait("scheduled exact delivery", lambda: saved()[0] == expected)
    return rows


def ringing():
    return "RingService" in shell("dumpsys", "activity", "services", APP)


def verify(rows, snoozed):
    wait("ring service to stop", lambda: not ringing())
    now = int(shell("date", "+%s")) * 1000

    def correct():
        scheduled, actual = saved()
        if snoozed:
            if not now + 570_000 <= scheduled <= now + 605_000:
                return False
        elif scheduled <= now + 600_000:
            return False
        return actual == [dict(rows[0], snoozed_until=scheduled if snoozed else 0), *rows[1:]]

    wait("ten-minute snooze" if snoozed else "daily alarms preserved", correct)


def home():
    seed("home")
    tap(button("Add alarm", "home"))
    button("Save alarm", "editor")
    shell("input", "keyevent", "BACK")
    for page in ("World", "Stopwatch", "Timer", "Alarms"):
        tap(button(page, "tabs"))
        time.sleep(0.6)
        capture("tool-" + page)


def shade(snooze):
    rows = seed("daily" if snooze else "repeat")
    shell("input", "keyevent", "HOME")
    wait("alarm service", ringing, 95)
    time.sleep(1)
    capture("heads-up" if snooze else "heads-up-repeat")
    notification("Snooze 10 min" if snooze else "Stop", "notification" if snooze else "stop")
    verify(rows, snooze)
    if snooze:
        # The countdown ticks every second, preventing uiautomator's idle wait.
        # Verify the live action and tap its position on the fixed Pixel 6 test device.
        def has_cancel():
            data = shell("dumpsys", "notification", "--noredact")
            return re.search(r'"Cancel snooze" -> PendingIntent.*' + re.escape(APP) + ' broadcastIntent', data)
        wait("published Cancel snooze action", has_cancel)
        shell("cmd", "statusbar", "expand-notifications")
        time.sleep(1)
        capture("snoozed")
        w, h = map(int, re.findall(r"([0-9]+)x([0-9]+)", shell("wm", "size"))[-1])
        shell("input", "tap", str(w * 29 // 100), str(h * 43 // 100))
        verify(rows, False)


def controls(action):
    rows = seed("repeat")
    if action != "volume":
        shell("input", "keyevent", "HOME")
        shell("input", "keyevent", "SLEEP")
        wait("screen off", lambda: "mWakefulness=Asleep" in shell("dumpsys", "power"), 8)
    wait("alarm service", ringing, 35)
    if action == "volume":
        button("Stop", "foreground")
        shell("input", "keyevent", "VOLUME_DOWN")
    elif action == "stop":
        tap(button("Stop", "ringing"))
    else:
        tap(button("Snooze · 10 min", "ringing-snooze"))
    verify(rows, action != "stop")
    if action == "volume":
        tap(button("Cancel snooze", "home-snoozed"))
        verify(rows, False)


def diagnostics(name):
    for label, read in [
        ("screen", lambda: capture(name + "-error")),
        ("hierarchy", lambda: screen(name + "-error")),
        ("prefs", lambda: saved()),
        ("notifications", lambda: shell("dumpsys", "notification", "--noredact")),
        ("alarms", lambda: shell("dumpsys", "alarm")),
        ("activity", lambda: shell("dumpsys", "activity", "services", APP)),
        ("window", lambda: shell("dumpsys", "window", "policy")),
    ]:
        try:
            value = read()
            if label not in ("screen", "hierarchy"):
                (OUT / f"{name}-{label}.txt").write_text(str(value))
        except Exception:
            traceback.print_exc()


def run(apk):
    if shell("getprop", "ro.kernel.qemu") != "1" and shell("getprop", "ro.boot.qemu") != "1":
        raise SystemExit("Expected an emulator")
    if shell("pm", "list", "packages", APP):
        raise SystemExit("Refusing to touch an existing app")
    OUT.mkdir(exist_ok=True)
    adb("install", "-g", apk)
    shell("run-as", APP, "id")
    shell("appops", "set", APP, "USE_FULL_SCREEN_INTENT", "allow")
    shell("settings", "put", "system", "screen_off_timeout", "600000")
    shell("settings", "put", "global", "heads_up_notifications_enabled", "1")
    shell("locksettings", "set-disabled", "false")
    failures = []
    for name, scenario in [
        ("home", home),
        ("notification-snooze", lambda: shade(True)),
        ("lock-stop", lambda: controls("stop")),
        ("volume", lambda: controls("volume")),
        ("lock-snooze", lambda: controls("snooze")),
        ("notification-stop", lambda: shade(False)),
    ]:
        print("Checking", name)
        try:
            scenario()
            print("PASS", name)
        except Exception:
            failures.append(name)
            (OUT / (name + "-failure.txt")).write_text(traceback.format_exc())
            traceback.print_exc()
            diagnostics(name)
    (OUT / "logcat.txt").write_text(shell("logcat", "-d", "-v", "threadtime"))
    if failures:
        raise SystemExit("Failed: " + ", ".join(failures))


if __name__ == "__main__":
    if os.environ.get("GITHUB_ACTIONS") != "true" or len(sys.argv) != 2:
        raise SystemExit("Run via clock-check.yml with one debug APK")
    serial = subprocess.check_output(["adb", "get-serialno"], text=True).strip()
    if not re.fullmatch(r"emulator-\d+", serial):
        raise SystemExit("Expected a single local emulator")
    run(sys.argv[1])
