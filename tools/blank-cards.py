#!/usr/bin/env python3
"""Makes core/src/main/resources/blank-*.gz: freshly formatted, empty cards, laid out as a camera does it.
Only the sectors that aren't zero are kept. Needs mkfs.exfat and mkfs.fat."""
import gzip, os, struct, subprocess, sys, tempfile

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../core/src/main/resources")

def exfat_sums(b):
    for base in (0, 12 * 512):
        s = 0
        for i in range(11 * 512):
            if i in (106, 107, 112): continue
            s = ((s >> 1) | (s << 31 & 0xffffffff)) + b[base + i] & 0xffffffff
        b[base + 11 * 512:base + 12 * 512] = struct.pack("<I", s) * 128

def card(name, total, start, kind, cluster):
    with tempfile.NamedTemporaryFile() as f:
        size = (total - start) * 512
        os.truncate(f.name, size)
        if kind == "exfat": subprocess.run(["mkfs.exfat", "-c", str(cluster), "-L", "EOS_DIGITAL", f.name], check=True, stdout=subprocess.DEVNULL)
        else: subprocess.run(["mkfs.fat", "-F32", "-s", str(cluster // 512), "-h", str(start), "-n", "EOS_DIGITAL", f.name], check=True, stdout=subprocess.DEVNULL)
        with open(f.name, "rb") as g: b = bytearray(g.read(96 << 20))
    if kind == "exfat":
        for base in (0, 12 * 512): struct.pack_into("<Q", b, base + 64, start)
        exfat_sums(b)
    mbr = bytearray(512)
    mbr[446:462] = struct.pack("<B3sB3sII", 0, b"\xfe\xff\xff", 7 if kind == "exfat" else 12, b"\xfe\xff\xff", start, total - start)
    mbr[510:] = b"\x55\xaa"
    out = bytearray(struct.pack(">Q", total))
    out += struct.pack(">Q", 0) + mbr
    zero = bytes(512)
    for i in range(len(b) // 512):
        s = bytes(b[i * 512:i * 512 + 512])
        if s != zero: out += struct.pack(">Q", start + i) + s
    with open(os.path.join(OUT, name), "wb") as f: f.write(gzip.compress(bytes(out), 9, mtime=0))
    print(name, os.path.getsize(os.path.join(OUT, name)))

card("blank-exfat-128.gz", 249737216, 32768, "exfat", 131072)
card("blank-exfat-8.gz", 15523840, 32768, "exfat", 32768)
card("blank-fat32-32.gz", 62333952, 8192, "fat32", 32768)
card("blank-fat32-1.gz", 3932160, 8192, "fat32", 16384)
