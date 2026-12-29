#!/usr/bin/env python3
"""Draws the icon: icon.svg, icon.png and Android's own. Needs rsvg-convert and Pillow.

An SD card, seen from its contacts, in the lit opening of an aperture with nine leaves. The lantern on it throws its
light at the contacts. Everything is on Android's grid of 108, of which the middle 72 show at most and 66 always.
"""
import io, math, pathlib, re, subprocess
from PIL import Image
root = pathlib.Path(__file__).resolve().parent.parent

# the card: 24 x 32 mm. From this side the cut corner is on the left
MM, X, Y = 1.708, 33.5, 26.4
def card():
    n = lambda mm: round(Y + mm * MM, 2)
    w, h, c, r = 24 * MM, 32 * MM, 4.1 * MM, 1.3 * MM
    f = lambda v: f"{v:.2f}"
    return (f"M{f(X+c+.9)},{Y}H{f(X+w-r)}a{f(r)},{f(r)} 0 0 1 {f(r)},{f(r)}V{n(8.6)}h-1.2V{n(11.6)}h1.2V{f(Y+h-r)}a{f(r)},{f(r)} 0 0 1 {f(-r)},{f(r)}H{f(X+r)}"
            f"a{f(r)},{f(r)} 0 0 1 {f(-r)},{f(-r)}V{n(10.2)}h.9V{n(8.6)}h-.9V{f(Y+c+.9)}q0,-.9 .65,-1.5L{f(X+c-.6)},{f(Y+.65)}q.65,-.65 1.5,-.65z")
# its nine contacts, 9 1 2 3 4 5 6 7 8 from the left: middle, width, distance from the top. 2.5 mm apart, the last ones closer
PINS = [(2.75, 1.6, 2.9)] + [(5.25 + 2.5 * i, 1.6, 1.1) for i in range(6)] + [(20.18, 1.5, 1.1), (21.9, 1.0, 1.1)]
def rect(x, y, w, h, r, fill): return f'<rect x="{x:.2f}" y="{y:.2f}" width="{w:.2f}" height="{h:.2f}" rx="{r}" fill="{fill}"/>'
pins = "".join(rect(X + (x - w / 2 - .24) * MM, Y + (t - .3) * MM, (w + .48) * MM, 4.8 * MM, .7, "#000000") + rect(X + (x - w / 2) * MM, Y + t * MM, w * MM, 4.2 * MM, .45, "#FFE7AE") for x, w, t in PINS)

def flame(x, y, s):
    p = [(0, -17), (3, -9), (11, -5), (11, 4.5), (11, 11.5), (6, 16), (0, 16), (-6, 16), (-11, 11.5), (-11, 4.5), (-11, -.5), (-8, -3), (-6, -6.5), (-5.4, -3.6), (-4.4, -2.2), (-3, -1.6), (-3.6, -7), (-2.4, -13), (0, -17)]
    q = [f"{x + a * s:.2f},{y + b * s:.2f}" for a, b in p]
    return f"M{q[0]}" + "".join("C" + " ".join(q[i:i + 3]) for i in range(1, len(q), 3)) + "z"
def star(x, y, r):
    k = r * .16
    return f'<path d="M{x},{y-r}Q{x+k},{y-k} {x+r},{y}Q{x+k},{y+k} {x},{y+r}Q{x-k},{y+k} {x-r},{y}Q{x-k},{y-k} {x},{y-r}z" fill="#FFF6DC"/>'

INK, EDGE = "#15181B", "#E9A23A"
def lantern(edge):
    e = f' stroke="{EDGE}" stroke-width="1.1" stroke-linejoin="round"' if edge else ""
    return (f'<path d="M45.2,58.5V52C45.2,38.5 62.8,38.5 62.8,52V58.5" fill="none" stroke="{EDGE if edge else INK}" stroke-width="{2.7 if edge else 1.7}" stroke-linecap="round"/>'
            f'<path d="M52,45.3h4v2.2h-4zM49.2,47.2h9.6l2.6,4.4h-14.8z" fill="{INK}"{e}/>'
            '<path d="M48.3,51.6h11.4c2.4,3.6 2.8,6 2.8,8.2s-.6,4.6 -2.3,7.4h-12.4c-1.7,-2.8 -2.3,-5.2 -2.3,-7.4s.4,-4.6 2.8,-8.2z" fill="url(#glass)"/>'
            f'<path d="{flame(54, 60, .36)}" fill="#C4570C"/><path d="{flame(54, 61.6, .2)}" fill="#FFF3CF"/>'
            f'<path d="M46.2,67.2h15.6v2.6h-15.6zM47.4,69.8h13.2l1.6,4.6a1.2,1.2 0 0 1 -1.2,1.6h-14a1.2,1.2 0 0 1 -1.2,-1.6z" fill="{INK}"{e}/>')

def leaves(n, r, turn, R=80):
    """[n] leaves around an opening with corners at [r]. Each edge runs on to the rim, as in a real one."""
    at = lambda i: (54 + r * math.cos(math.radians(turn + i * 360 / n)), 54 + r * math.sin(math.radians(turn + i * 360 / n)))
    def on(p, q):
        dx, dy = q[0] - p[0], q[1] - p[1]; l = math.hypot(dx, dy); dx /= l; dy /= l
        b = (p[0] - 54) * dx + (p[1] - 54) * dy; t = -b + math.sqrt(b * b - r * r + R * R)
        return p[0] + dx * t, p[1] + dy * t
    out = ""
    for i in range(n):
        a, b, before = at(i), at(i + 1), at(i - 1)
        c, d = on(a, b), on(before, a)
        out += f'<path d="M{a[0]:.2f},{a[1]:.2f}L{b[0]:.2f},{b[1]:.2f}L{c[0]:.2f},{c[1]:.2f}A{R},{R} 0 0 0 {d[0]:.2f},{d[1]:.2f}z" fill="url(#steel)" stroke="#07080A" stroke-width=".9" stroke-linejoin="round"/>'
    return out

def shade(id, stops, how): return f'<{how.split()[0]} id="{id}" {how.split(" ", 1)[1]}>' + "".join(f'<stop offset="{o}" stop-color="{c}"' + (f' stop-opacity="{a}"' if a < 1 else "") + "/>" for o, c, a in stops) + f"</{how.split()[0]}>"
slant = 'linearGradient x1="0" y1="0" x2="1" y2="1"'
glow = 'radialGradient gradientUnits="userSpaceOnUse" cx="54" cy="{}" r="{}"'
defs = "<defs>" + shade("steel", [(0, "#4A525A", 1), (1, "#1C2024", 1)], slant) + shade("body", [(0, "#1E2226", 1), (1, "#090A0C", 1)], slant) \
    + shade("open", [(0, "#FFE6AE", 1), (.6, "#FFBE4A", 1), (1, "#DE821C", 1)], glow.format(56, 31)) \
    + shade("halo", [(0, "#FFE9B0", .95), (.45, "#FFB53E", .55), (1, "#F08A1D", 0)], glow.format(62.8, 23.1)) \
    + shade("glass", [(0, "#FFF7DF", 1), (.5, "#FFD067", 1), (1, "#EE8B1F", 1)], glow.format(60, 11)) \
    + shade("beam", [(0, "#FFC04D", .22), (1, "#FFD98C", .95)], 'linearGradient gradientUnits="userSpaceOnUse" x1="0" y1="26" x2="0" y2="60"') \
    + f'<clipPath id="card"><path d="{card()}"/></clipPath></defs>'
LAMP = '<g transform="translate(54 62.8) scale(.88) translate(-54 -58.7)">'
back = '<rect width="108" height="108" fill="url(#open)"/>' + leaves(9, 29.4, -10)
front = (f'<g transform="translate(54 54) scale(.79) translate(-54 -53.7)"><path d="{card()}" fill="url(#body)"/><g clip-path="url(#card)"><path d="M48,62L35,26H73L60,62z" fill="url(#beam)"/>'
         f'<rect width="108" height="108" fill="url(#halo)"/></g><path d="{card()}" fill="none" stroke="#7A838C" stroke-width=".8"/>{pins}{LAMP}{lantern(True)}{lantern(False)}</g>'
         + star(41, 47, 3) + star(67.2, 45.5, 3.4) + star(68.8, 56, 1.9) + star(39.6, 57.5, 1.9) + "</g>")
def svg(what, box="0 0 108 108"): return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{box}">{defs}{what}</svg>\n'
def png(text, n): return subprocess.run(["rsvg-convert", "-w", str(n), "-h", str(n)], input=text.encode(), stdout=subprocess.PIPE, check=True).stdout

whole = svg('<clipPath id="r"><rect x="18" y="18" width="72" height="72" rx="17"/></clipPath><g clip-path="url(#r)">\n' + back + "\n" + front + "\n</g>", "18 18 72 72")
(root / "icon.svg").write_text(whole)
(root / "icon.png").write_bytes(png(whole, 512))

# Android: two layers, as pictures. Its own drawings can't cut out and shade like this everywhere
res = root / "app/src/main/res"
for name, k in dict(mdpi=1, hdpi=1.5, xhdpi=2, xxhdpi=3, xxxhdpi=4).items():
    (res / f"drawable-{name}").mkdir(exist_ok=True)
    for file, what in (("ic_back", back), ("ic_front", front)):
        big = Image.open(io.BytesIO(png(svg(what), 864)))
        small = big.resize((int(108 * k),) * 2, Image.LANCZOS)
        (small.convert("RGB") if file == "ic_back" else small).save(res / f"drawable-{name}/{file}.webp", quality=92, method=6)

# one color, for themed icons: the card with its contacts and the lantern cut out of it
def lamp(d): return re.sub(r"(-?[\d.]+),(-?[\d.]+)", lambda m: f"{54 + (float(m[1]) - 54) * .98:.2f},{63 + (float(m[2]) - 58.7) * .98:.2f}", d)
box = lambda x, y, w, h: f"M{x:.2f},{y:.2f}h{w:.2f}v{h:.2f}h{-w:.2f}z"
mono = card() + "".join(box(X + (x - w / 2) * MM, Y + t * MM, w * MM, 4.2 * MM) for x, w, t in PINS) + lamp(
    "M43.6,51L43.6,50C43.6,36 64.4,36 64.4,50L64.4,51L62.4,51L62.4,50C62.4,38.8 45.6,38.8 45.6,50L45.6,51z"
    "M49.4,46.4L58.6,46.4L61.2,51L46.8,51z"
    "M48,52.4L60,52.4C62.2,56 62.6,58 62.6,59.8C62.6,62 61.8,64.4 60.4,66.6L47.6,66.6C46.2,64.4 45.4,62 45.4,59.8C45.4,58 45.8,56 48,52.4z"
    "M46.8,68L61.2,68L62.4,74.8L45.6,74.8z") + lamp(flame(54, 60, .34))
(res / "drawable/ic_mono.xml").write_text('<!-- Made by tools/icon.py -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
    f'    <group android:pivotX="54" android:pivotY="53.7" android:scaleX="0.95" android:scaleY="0.95">\n        <path android:pathData="{mono}" android:fillColor="#FFFFFF" android:fillType="evenOdd"/>\n    </group>\n</vector>\n')
(res / "mipmap-anydpi-v26/ic_launcher.xml").write_text('<!-- Made by tools/icon.py -->\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@drawable/ic_back"/>\n    <foreground android:drawable="@drawable/ic_front"/>\n    <monochrome android:drawable="@drawable/ic_mono"/>\n</adaptive-icon>\n')
