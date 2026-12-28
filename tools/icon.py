#!/usr/bin/env python3
"""Draws the icon: icon.svg, icon.png (needs rsvg-convert) and Android's own. One list of shapes for all of them."""
import pathlib, subprocess
root = pathlib.Path(__file__).resolve().parent.parent
ink = "#1D2B2B"
circle = lambda x, y, r: f"M{x-r},{y}a{r},{r} 0 1,0 {2*r},0a{r},{r} 0 1,0 {-2*r},0z"
def box(x, y, w, h, r): return f"M{x+r},{y}h{w-2*r}a{r},{r} 0 0,1 {r},{r}v{h-2*r}a{r},{r} 0 0,1 {-r},{r}h{-(w-2*r)}a{r},{r} 0 0,1 {-r},{-r}v{-(h-2*r)}a{r},{r} 0 0,1 {r},{-r}z"
# on Android's grid of 108, of which the middle 66 always show
shapes = [
    ("fill", "#4A4226", "M14,96 L30,50 L70,77 L24,102z"),
    ("fill", "#FFDF94", circle(59, 49, 29.5)),
    ("fill", "#FFEBB8", circle(57, 47, 22)),
    ("fill", "#22000000", "M46.5,32h18l9,9v29.5a3.5,3.5 0 0,1 -3.5,3.5h-23.5a3.5,3.5 0 0,1 -3.5,-3.5v-35a3.5,3.5 0 0,1 3.5,-3.5z"),
    ("fill", "#2F6F73", "M45,30h18l9,9v29.5a3.5,3.5 0 0,1 -3.5,3.5h-23.5a3.5,3.5 0 0,1 -3.5,-3.5v-35a3.5,3.5 0 0,1 3.5,-3.5z"),
    *[("fill", "#F0C766", box(45.2 + i * 4.6, 32.6, 2.8, 6, 0.8)) for i in range(4)],
    ("fill", "#FBF7EA", box(45.2, 42.5, 23.6, 23.5, 3.4)),
    ("fill", ink, circle(51.6, 51.5, 2.2)), ("fill", ink, circle(62.4, 51.5, 2.2)),
    ("fill", "#FFFFFF", circle(52.4, 50.7, 0.7)), ("fill", "#FFFFFF", circle(63.2, 50.7, 0.7)),
    ("line", ink, "M52.6,57.3 A5,4.4 0 0,0 61.4,57.3"),
]
def svg():
    out = []
    for kind, c, d in shapes:
        a = ""
        if len(c) == 9: a, c = f' fill-opacity="{int(c[1:3], 16) / 255:.2f}"', "#" + c[3:]
        out.append(f'<path d="{d}" fill="{c}"{a}/>' if kind == "fill" else f'<path d="{d}" fill="none" stroke="{c}" stroke-width="1.7" stroke-linecap="round"/>')
    return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 14 72 72"><defs><clipPath id="r"><rect x="18" y="14" width="72" height="72" rx="16"/></clipPath></defs><g clip-path="url(#r)"><rect x="18" y="14" width="72" height="72" fill="#0F2424"/>\n' + "\n".join(out) + "\n</g></svg>\n"
(root / "icon.svg").write_text(svg())
v = "\n".join(f'    <path android:pathData="{d}" android:fillColor="{c}"/>' if k == "fill" else f'    <path android:pathData="{d}" android:strokeColor="{c}" android:strokeWidth="1.7" android:strokeLineCap="round"/>' for k, c, d in shapes)
mono = "M45,30h18l9,9v29.5a3.5,3.5 0 0,1 -3.5,3.5h-23.5a3.5,3.5 0 0,1 -3.5,-3.5v-35a3.5,3.5 0 0,1 3.5,-3.5z" + circle(51.6, 51.5, 2.6) + circle(62.4, 51.5, 2.6) + "M51,58.5a7,6 0 0,0 12,0l-1.6,-1.2a5,4 0 0,1 -8.8,0z"
head = '<!-- Made by tools/icon.py -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
res = root / "app/src/main/res"
(res / "drawable/ic_front.xml").write_text(head + v + "\n</vector>\n")
(res / "drawable/ic_mono.xml").write_text(head + f'    <path android:pathData="{mono}" android:fillColor="#FFFFFF" android:fillType="evenOdd"/>\n</vector>\n')
(res / "mipmap-anydpi-v26/ic_launcher.xml").write_text('<!-- Made by tools/icon.py -->\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@color/icon"/>\n    <foreground android:drawable="@drawable/ic_front"/>\n    <monochrome android:drawable="@drawable/ic_mono"/>\n</adaptive-icon>\n')
subprocess.run(["rsvg-convert", "-w", "512", "-h", "512", root / "icon.svg", "-o", root / "icon.png"], check=True)
