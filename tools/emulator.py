#!/usr/bin/env python3
"""Uses the released app on an emulator as a finger would, by what the screen says. emulator.py app.apk out-folder card|build|film"""
import os, re, subprocess, sys, time
apk, out, part = sys.argv[1:]
os.makedirs(out, exist_ok=True)
APP = "com.au12.magiclanternmobile"
def adb(*a, binary=False):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    except subprocess.TimeoutExpired: print("NO ANSWER to", a); return b"" if binary else ""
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
    # the whole text first, then only its beginning: there is "Magic Lantern", and "Magic Lantern is ready"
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
def key(n): adb("shell", "input", "keyevent", str(n)); time.sleep(1.2)
def swipe(): adb("shell", "input", "swipe", "500", "1700", "500", "500", "300"); time.sleep(1)
def reach(text, times=8):
    """Goes down the page until it is there, away from the edges where it can't be tapped"""
    for _ in range(times):
        p = find(text, screen())
        if p and p[1] < 1950: break
        swipe()
    tap(text)
def down(text):
    """Only brings it onto the screen, first further down, then further up"""
    for i in range(16):
        p = find(text, screen())
        if p and 400 < p[1] < 1950: return
        adb("shell", "input", "swipe", *(("500", "1500", "500", "800") if i < 7 else ("500", "800", "500", "1500")), "400"); time.sleep(1)
def fetch(button):
    """The emulator's own network drops now and then. The app says so, and a second tap is what a person would do"""
    for left in (2, 1, 0):
        tap(button); end = time.time() + 180
        while time.time() < end:
            x = screen()
            if find("Make a setup from it", x): return
            if find("Nothing was downloaded", x): print("NOT DOWNLOADED:", re.findall(r'text="([^"]+)"', x)[5:8]); shot(f"22-lost-{left}"); break
            time.sleep(1)
    see("Make a setup from it", 5)
def switch(name):
    y = see(name)[1]; adb("shell", "input", "tap", "960", str(y)); time.sleep(4)
try:
    print(adb("install", "-r", apk))
    adb("logcat", "-c"); live = open(f"{out}/live.txt", "wb"); subprocess.Popen(["adb", "logcat", "-v", "time"], stdout=live) # what it said last, if the emulator dies
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    for _ in range(60): # its launcher is slow to come
        if "isn't responding" not in screen(): break
        adb("shell", "input", "keyevent", "4"); time.sleep(2)
    for _ in range(6): # and may come in front of the app when it does
        print(adb("shell", "am", "start", "-W", "-n", f"{APP}/com.au12.mlm.MainActivity")); time.sleep(4)
        if find("Magic Lantern for your camera", screen()): break
    see("Magic Lantern for your camera"); time.sleep(2); shot("00-first"); 
    if part == "card":
        # the setup, as far as it goes without a card reader. The phone's own Back is the page's arrow
        tap("Set up a card"); see("Which camera is it for?"); time.sleep(1); shot("00-camera"); tap("Search"); [(adb("shell", "input", "text", c), time.sleep(0.5)) for c in "eos6d"]; time.sleep(1); tap("EOS 6D"); see("Has Magic Lantern run"); shot("00-chosen"); tap("No"); tap("Continue")
        see("Which firmware"); reach("1.1.6"); shot("00-firmware"); tap("Continue"); see("Get the build"); see("Open Magic Lantern's page"); time.sleep(1); shot("00-build")
        key(4); see("Which firmware"); key(4); see("Which camera is it for?"); key(4); see("Go on: step 1"); shot("00-left"); assert adb("shell", "pidof", APP).strip()
        tap("Is it safe?"); time.sleep(1); shot("00-safe"); key(4); tap("Settings"); time.sleep(1); shot("00-settings"); tap("Practice card") # an emulator has no USB
        see("Nothing was changed"); time.sleep(3); shot("01-card")
        # photos to the phone, and every one of them is there
        n = int(re.search(r'text="(\d+) photos', screen())[1]); tap("Choose photos"); time.sleep(3); shot("02-photos"); key(4)
        reach("Copy "); see("All ", 120); shot("03-copied"); tap("Where they are"); time.sleep(0.5); tap("Can I erase"); time.sleep(1); shot("03-erase")
        l = adb("shell", "ls", "/sdcard/DCIM/Camera\\ card"); m = adb("shell", "ls", "/sdcard/Download/Camera\\ card"); print(n, "photos", l, "downloads:", m)
        tap("Done"); see("All on this phone"); shot("04-safe")
        reach("More"); time.sleep(1); shot("05-more")
        tap("Logs and files"); see("CRASH00.LOG"); time.sleep(1); shot("06-logs"); tap("Save all logs"); see("Saved: logs-"); n = adb("shell", "ls", "/sdcard/Download/Camera\\ files"); print(n); assert n.startswith("logs-practice-") and n.strip().endswith(".zip"), n
        time.sleep(4); tap("PRACTICE.LOG"); time.sleep(2); shot("06-log"); tap("Back"); tap("Back")
        # nobody has to, but everybody can
        reach("Recover deleted photos"); time.sleep(1); shot("07-recover"); tap("Search the card"); t = time.time(); see("Copy ", 300); print("searched in", int(time.time() - t), "s"); shot("07-found"); tap("Back")
        reach("Check and repair"); tap("Check the card"); see("Here is what was found", 120); time.sleep(1); shot("08-found"); tap("Write the changes"); see("The card is repaired", 120); time.sleep(1); shot("08-repaired"); tap("OK"); see("Written and compared"); shot("08-home")
        reach("More"); reach("Test the card"); time.sleep(1); tap("Quick test"); see("Nothing wrong was found", 180); time.sleep(1); shot("09-tested"); tap("Back"); tap("Back")
        reach("Modules"); see("Advanced intervalometer"); time.sleep(1); shot("10-modules"); switch("Advanced intervalometer")
        for m in ("Lua scripts", "Benchmarks"): down(m); switch(m)
        shot("10-on"); down("Lua scripts"); tap("Lua scripts"); time.sleep(1); shot("10-module"); swipe(); see("Replace it with a file"); tap("Back"); reach("Find the bad module"); tap("Begin"); see("All modules are off"); time.sleep(1); shot("11-hunt")
        for i in range(6):
            if find("Done", screen()): break
            tap("It works now"); time.sleep(4); shot(f"11-hunt-{i + 2}")
        see("It is "); time.sleep(1); shot("11-found"); tap("Done"); tap("Back")
    elif part == "build":
        tap("Settings"); tap("Practice card"); see("Nothing was changed")
        # off the card, and on it again
        reach("Magic Lantern"); see("Change the build"); time.sleep(1); shot("12-lantern"); reach("Remove from this card"); time.sleep(1); shot("12-remove"); tap("Remove"); see("Set up Magic Lantern", 90); time.sleep(1); shot("12-off")
        tap("Builds"); time.sleep(1); shot("13-builds"); tap("Magic Lantern"); see("Put on this card"); shot("13-build"); tap("Put on this card"); see("Install Magic Lantern?"); see("Not now"); time.sleep(1); shot("13-plan")
        tap("Install"); time.sleep(0.5); shot("14-writing"); see("Magic Lantern is on the card", 120); time.sleep(2); shot("14-installed"); tap("Next: in the camera"); time.sleep(1); shot("14-camera"); tap("Back")
        # a fresh start: photos and setup first
        tap("Card"); reach("More"); reach("Fresh start for this card"); time.sleep(1); shot("15-fresh")
        if find("Copy and compare", screen()): tap("Copy and compare"); see("Done", 120); tap("Done"); tap("Card"); reach("More"); reach("Fresh start for this card")
        tap("Save it"); see("Now in the camera", 60); time.sleep(1); shot("15-steps"); tap("Back"); tap("Back")
        tap("Help"); time.sleep(1); shot("16-help"); tap("It doesn't start"); tap("Look at this card"); see("The card looks right"); time.sleep(2); shot("16-start"); tap("Back"); reach("How it starts"); time.sleep(1); shot("17-topic"); tap("Back")
        # a build that a browser has downloaded, opened with the app
        import zipfile
        name = "magiclantern.2025-06-20.6D.116.zip"
        with zipfile.ZipFile(name, "w") as z:
            z.writestr("autoexec.bin", b"not a real one" * 9000); z.writestr("ML/modules/6D_116.sym", "00001000 printf\n"); z.writestr("ML/fonts/argnor23.rbf", b"x" * 900)
        print(adb("push", name, "/sdcard/Download/" + name))
        def sh(c):
            r = subprocess.run(["adb", "shell", c], capture_output=True, timeout=120); t = (r.stdout + r.stderr).decode(errors="replace"); print("$", c, "\n", t[:600]); return t
        # as a file manager would hand it over
        sh("content insert --uri content://media/external/downloads --bind _display_name:s:" + name + " --bind mime_type:s:application/zip")
        rows = re.findall(r"_id=(\d+), _display_name=(\S+)", sh("content query --uri content://media/external/downloads --projection _id:_display_name"))
        for row, n in rows:
            if n.startswith("magiclantern"):
                uri = "content://media/external/downloads/" + row
                sh(f"content write --uri {uri} < /sdcard/Download/{name}")
                sh(f"am start -a android.intent.action.VIEW -t application/zip -d {uri} --grant-read-uri-permission -n {APP}/com.au12.mlm.MainActivity"); time.sleep(4)
                if find("Keep it on this phone", screen()): print("handed over"); break
                print("not from", uri); shot("not-" + row)
        else: # with the button in the app, in Android's own window for files
            adb("shell", "input", "keyevent", "4"); adb("shell", "am", "start", "-n", f"{APP}/com.au12.mlm.MainActivity"); tap("Builds"); reach("Add a file"); time.sleep(4); shot("files")
            if not find("magiclantern", screen()): tap("Show roots"); tap("Downloads"); time.sleep(2); shot("files-2")
            tap("magiclantern")
        see("Keep it on this phone"); see("EOS 6D"); shot("18-arrived"); tap("Keep it on this phone"); see("Make a setup from it"); shot("19-kept"); tap("Back"); tap("Builds"); time.sleep(1); shot("20-builds")
        tap("Settings"); time.sleep(1); shot("21-settings"); reach("Send a report"); tap("Share the report"); time.sleep(4); shot("22-share")
        adb("shell", "input", "keyevent", "4"); time.sleep(1)
        adb("shell", "am", "start", "-n", f"{APP}/com.au12.mlm.MainActivity"); tap("Back"); tap("Back"); tap("Card"); tap("Practice card. Tap"); see("Magic Lantern for your camera"); shot("23-end")
    else:
        time.sleep(60) # until it has settled
        # the film creator, out of the app and without a network
        tap("Settings"); tap("Choose your camera"); tap("Search"); [(adb("shell", "input", "text", c), time.sleep(0.5)) for c in ("e", "o", "s", "r")]; time.sleep(2); shot("22-search"); tap("EOS R"); time.sleep(1); tap("Back"); tap("Builds"); time.sleep(1)
        # the real newest Filmback, from the real GitHub
        reach("Get a build"); see("Download the newest"); shot("22-get"); fetch("Download the newest"); time.sleep(1); shot("22-fetched")
        assert re.search(r'text="Filmback \d+\.\d+\.\d+"', screen()); tap("Back"); reach("Get a build"); see("Look for a newer one"); shot("22-again"); fetch("Look for a newer one"); shot("22-same"); tap("Back")
        time.sleep(1); shot("23-builds"); reach("Film creator")
        for n in range(3):
            end = time.time() + 90
            while time.time() < end and not find("Save this print", screen()) and not find("This phone's page viewer", screen()) and adb("shell", "pidof", APP).strip(): time.sleep(1)
            if adb("shell", "pidof", APP).strip(): break
            # Google's services renew themselves on a fresh emulator, and Android then ends every app that uses them
            print("ENDED:", [l for l in adb("logcat", "-d").splitlines() if "Killing" in l and APP in l]); time.sleep(30)
            adb("shell", "am", "start", "-W", "-n", f"{APP}/com.au12.mlm.MainActivity"); tap("Builds"); reach("Film creator")
        time.sleep(2); shot("24-lab")
        if find("This phone's page viewer", screen()): print("The page viewer here is too old for the film creator, and the app says so")
        else:
            tap("Save this print"); see("Saved. In the gallery"); shot("25-print"); n = adb("shell", "ls", "-l", "/sdcard/DCIM/Film\\ prints"); print(n); assert ".jpg" in n, n
            tap("Make"); time.sleep(3); shot("26-make"); tap("Surprise me"); time.sleep(3); tap("Save film"); see("Saved with your films"); shot("27-film")
            tap("Camera"); time.sleep(6); shot("28-camera"); tap("To the films"); time.sleep(2); shot("29-films"); see("Your own"); reach("Portra 400"); time.sleep(1); shot("30-film"); tap("Open it in the film creator"); see("Save film", 90); time.sleep(3); shot("31-again"); tap("Back")
        print("\n".join(l for l in adb("logcat", "-d").splitlines() if "filmlab" in l or "chromium" in l)[-3000:])
    crash = adb("logcat", "-d", "-b", "crash"); print(crash)
    assert APP not in crash
    print("ok")
finally:
    open(f"{out}/logcat.txt", "w").write(adb("logcat", "-d"))
