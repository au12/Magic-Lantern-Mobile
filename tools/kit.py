#!/usr/bin/env python3
"""Takes Magic Lantern for the EOS R, and only that, out of a release of Filmback, for kits/eosr.zip.

    tools/kit.py Filmback-EOSR-0.1.0.zip
"""
import os, sys, zipfile
src = zipfile.ZipFile(sys.argv[1]); out = os.path.join(os.path.dirname(__file__), '..', 'kits', 'eosr.zip')
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for i in src.infolist():
        path = i.filename.split('/', 1)[1] if '/' in i.filename else i.filename
        name = path.rsplit('/', 1)[-1].lower()
        ours = path.upper().startswith('CARD/FILMBACK/') or name.startswith('filmback.') or name in ('films-known.txt', 'license-films.md', 'license-letters.txt', 'read-me-first.txt', 'prepare-card.sh')
        if i.is_dir() or ours: continue
        data = src.read(i)
        if name == 'sources.txt': data = b''.join(l for l in data.splitlines(True) if b'Magic Lantern' in l)
        n = zipfile.ZipInfo('Magic-Lantern-EOSR/' + path, i.date_time); n.compress_type = zipfile.ZIP_DEFLATED; n.external_attr = i.external_attr
        z.writestr(n, data)
print(out, os.path.getsize(out))
