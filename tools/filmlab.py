#!/usr/bin/env python3
"""filmlab.py - takes the Film Lab over from au12/Filmback, and fits it into the app.

    tools/filmlab.py ../filmback

That repository has to be at the commit that the page is to come from. It gets the cameras' engines
that are pinned there, puts the page together, and this puts the result into filmlab/lab. Only a few
places are changed, and each has to be found exactly once: where the page saves, shares and speaks of
a browser. What draws, develops and writes a film is as it was.

GPL-3.0-or-later. Part of Magic Lantern Mobile."""
import glob
import os
import re
import shutil
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "filmlab", "lab")
# photos to take with the camera on the page. All eight would be 33 MB
SCENES = ["flowers", "hall", "bridge", "fireworks"]


def change(path, *places):
    with open(path) as f:
        s = f.read()
    for old, new in places:
        if s.count(old) != 1:
            sys.exit(f"{os.path.basename(path)}: found {s.count(old)} times, and not once: {old[:80]}")
        s = s.replace(old, new)
    with open(path, "w") as f:
        f.write(s)


def main(repo):
    if subprocess.run(["git", "status", "--porcelain", "--untracked-files=no"], cwd=repo, capture_output=True, text=True).stdout.strip():
        sys.exit("There are changes in that repository. Commit them first")
    commit = subprocess.run(["git", "rev-parse", "HEAD"], cwd=repo, check=True, capture_output=True, text=True).stdout.strip()
    subprocess.run([sys.executable, "lab/cameras.py", "fetch"], cwd=repo, check=True)
    subprocess.run(["sh", "lab/build.sh", "build/app", "--pinned"], cwd=repo, check=True)
    shutil.rmtree(OUT, ignore_errors=True)
    shutil.copytree(os.path.join(repo, "build", "app"), OUT)
    subprocess.run(["node", os.path.join(HERE, "filmlab", "cans.cjs"), OUT, os.path.join(OUT, "cans")], check=True)

    shutil.copy(os.path.join(HERE, "filmlab", "phone.js"), OUT)
    shutil.copy(os.path.join(repo, "films", "LICENSE.md"), os.path.join(OUT, "films", "LICENSE.md"))
    # every film that has ever come with Filmback: the app tells from it which ones on a card nobody has changed
    shutil.copy(os.path.join(repo, "films", "SHIPPED.TXT"), os.path.join(OUT, "films", "shipped.txt"))
    change(os.path.join(OUT, "index.html"),
           ('<script type="module" src="lab.js', '<script src="phone.js"></script>\n<script type="module" src="lab.js'),
           ("Save it, copy the file into <b>FILMBACK/FILMS</b> on the card, and it is there on yours, too.", "Save it, and the app offers to put it on the card for yours."),
           ("built for the browser:", "built for a page:"),
           ("Drop photos, a folder or a film. Nothing leaves your browser.", "Drop photos or a film. Nothing leaves your phone."))
    change(os.path.join(OUT, "lab.js"),
           ('function save(blob, name) { const a = el("a"); a.href = URL.createObjectURL(blob); a.download = name; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 60000); }',
            "const save = (blob, name) => phone.save(blob, name);"),
           ('save(new Blob([write(film)], { type: "text/plain" }), fileName(film)); spin = 0.12; out = 0; roll(); toast(`${fileName(film)} saved. Copy it into FILMBACK/FILMS on the card.${needs()}`);',
            'const can = el("canvas"), pen = can.getContext("2d"); can.width = 176; can.height = 252; pen.scale(2, 2); drawCan(pen, 6, 2, 120, labelOf(cam, film, 1024), 0); phone.film(write(film), fileName(film), needs().trim(), can.toDataURL("image/webp", 0.86)); spin = 0.12; out = 0; roll();'),
           ('const u = location.href.split("#")[0] + "#f=" + toLink(film); history.replaceState(null, "", u); try { await navigator.clipboard.writeText(u); toast("The link is copied. The whole film is in it."); } catch { toast("The link is in the address bar. The whole film is in it."); }',
            'phone.share("https://au12.github.io/Filmback/#f=" + toLink(film), film.name);'),
           ("else if (own() && photos.length > 1) whole(); else one(aim);", "else if (own() && photos.length > 1) whole(phone.folder()); else one(aim);"),
           ("!window.showDirectoryPicker;", "true;"),
           ("`, in the folder ${where.name}`", '", in the gallery, album Film prints"'),
           ('fields(); pages(); newLabel(true); mode(location.hash === "#camera" && TRY ? "try" : "develop");', 'fields(); pages(); newLabel(true); mode(location.hash === "#camera" && TRY ? "try" : location.hash.startsWith("#make") || given ? "make" : "develop");'),
           ('try { if (m) film = fromLink(m[1]);', 'const given = phone.first(); try { if (given) film = read(given); else if (m) film = fromLink(m[1]);'))
    with open(os.path.join(OUT, "style.css"), "a") as f:
        f.write("\n/* in the app: a phone's page can't be given a folder */\n#folder { display: none !important; }\nbody { overflow-x: hidden; }\n@media (max-width: 400px) { .tools { gap: 4px; } .tools button { padding: 6px 7px; font-size: 14px; } .tools .icon { width: 32px; min-width: 32px; padding: 6px 4px; } }\n@media (max-width: 345px) { .tools .icon { display: none; } }\n")
    r = glob.glob(os.path.join(OUT, "cameras", "eosr-*"))[0]
    with open(os.path.join(r, "screen.js")) as f:
        was = re.search(r"const SCENES = \[[^\]]*\];", f.read()).group(0)
    for n in re.findall(r'"(\w+)"', was):
        if n not in SCENES:
            os.remove(os.path.join(r, "raw", n + ".CR3"))
            os.remove(os.path.join(r, "view", n + ".jpg"))
    change(os.path.join(r, "screen.js"), (was, "const SCENES = [" + ", ".join(f'"{n}"' for n in SCENES) + "];"), ("a card in your browser's memory", "a card in your phone's memory"))
    # the app draws its own icon, and has these letters already
    with open(os.path.join(OUT, "SOURCE"), "w") as f:
        f.write(f"https://github.com/au12/Filmback commit {commit}\nPut here by tools/filmlab.py. Change it there, not here.\n")
    size = sum(os.path.getsize(os.path.join(d, n)) for d, _, l in os.walk(OUT) for n in l)
    print(f"filmlab/lab from {commit[:7]}, {size / 1e6:.1f} MB")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
