#!/usr/bin/env python3
"""Uses the released app on an emulator as a finger would, by what the screen says. emulator.py app.apk out-folder"""
import os, re, subprocess, sys, time
apk, out = sys.argv[1:]
os.makedirs(out, exist_ok=True)
APP = "com.au12.magiclanternmobile"
def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if binary else r.stdout.decode(errors="replace")
def screen():
    for _ in range(5):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        x = adb("shell", "cat", "/sdcard/ui.xml")
        if "<hierarchy" in x: return x
        time.sleep(1)
    return ""
def shot(name):
    with open(f"{out}/{name}.png", "wb") as f: f.write(adb("exec-out", "screencap", "-p", binary=True))
def find(text, x):
    # the whole text first, then only its beginning: there is "More", and "More that can be done"
    nodes = [m[0] for m in re.finditer(r"<node [^>]*>", x)]
    for n, end in [(n, e) for e in ('"', "") for n in nodes]:
        if f'text="{text}{end}' in n or f'content-desc="{text}{end}' in n:
            b = list(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()))
            if b[2] > b[0] and b[3] > b[1]: return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def see(text, seconds=60):
    end = time.time() + seconds
    while time.time() < end:
        x = screen()
        p = find(text, x)
        if p: return p
        # the emulator's own windows
        for close in ("Wait", "Close app"):
            q = find(close, x)
            if q and "isn't responding" in x and APP not in x: adb("shell", "input", "tap", *map(str, q))
        time.sleep(0.5)
    x = screen(); shot("failed"); open(f"{out}/failed.xml", "w").write(x)
    print("ON THE SCREEN:", [t for t in re.findall(r'text="([^"]+)"', x)])
    print(adb("logcat", "-d", "-t", "4000", "*:E")[-2500:])
    raise SystemExit(f"'{text}' never showed")
def tap(text, seconds=60):
    see(text, seconds); time.sleep(0.6)
    x, y = see(text); adb("shell", "input", "tap", str(x), str(y)); time.sleep(0.8)
def swipe(): adb("shell", "input", "swipe", "500", "1700", "500", "500", "300"); time.sleep(1)
try:
    print(adb("install", "-r", apk))
    adb("logcat", "-c"); adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    for _ in range(60): # its launcher is slow to come
        if "isn't responding" not in screen(): break
        adb("shell", "input", "keyevent", "4"); time.sleep(2)
    print(adb("shell", "am", "start", "-W", "-n", f"{APP}/com.au12.mlm.MainActivity"))
    tap("Try") # it says something else on a phone without USB
    see("128 GB card connected"); shot("0-connected"); tap("Check card"); see("3 problems found"); time.sleep(1); shot("1-found")
    tap("Log"); see("Share"); shot("1-log"); tap("Back")
    tap("Photos"); see("Copy all 24"); time.sleep(3); shot("2-photos")
    tap("Copy all 24"); see("All of them are on the phone"); shot("3-copied")
    n = adb("shell", "ls", "/sdcard/DCIM/Camera\\ card"); print(n); m = adb("shell", "ls", "/sdcard/Download/Camera\\ card"); print("downloads:", m)
    if len(n.split()) < 24: n += m # Android 15 takes no CR3 into the gallery
    assert len(n.split()) == 24, n
    tap("Back"); tap("Review the repair"); time.sleep(1); shot("4-review"); tap("Write the changes")
    see("Card repaired and verified"); time.sleep(1); shot("6-verified")
    tap("Modules"); see("filmback"); time.sleep(1); shot("7-modules"); tap("doom"); time.sleep(1); tap("Keep"); tap("Back")
    tap("More"); see("Check it again"); shot("8-more"); swipe(); tap("Send this app"); tap("Share the report"); time.sleep(4); shot("9-share")
    adb("shell", "input", "keyevent", "4"); time.sleep(1)
    adb("shell", "am", "start", "-n", f"{APP}/com.au12.mlm.MainActivity"); tap("Back"); tap("Back")
    tap("Leave practice"); see("Try")
    crash = adb("logcat", "-d", "-b", "crash"); print(crash)
    assert APP not in crash
    print("ok")
finally:
    open(f"{out}/logcat.txt", "w").write(adb("logcat", "-d"))
