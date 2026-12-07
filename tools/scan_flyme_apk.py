# -*- coding: utf-8 -*-
"""Scan a Flyme partition image for desktop / launcher markers.

Run after `flyme_payload.py extract <zip> <partition>`:

    python tools/scan_flyme_apk.py images/system.img

It reports the package names (`com.meizu.*`) and launcher class names it finds,
which is what the LSPosed modules need for their class lookups.
"""
import re
import sys
from collections import Counter

PATTERNS = {
    'meizu_pkg': re.compile(rb'com\.meizu\.[a-zA-Z0-9_.]{3,60}'),
    'launcher_cls': re.compile(rb'[a-zA-Z0-9_./$]{0,60}(?:[Ll]auncher|[Ll]aucher)[a-zA-Z0-9_/$]{0,60}'),
    'desktop_cls': re.compile(rb'[a-zA-Z0-9_./$]{0,60}[Dd]esktop[a-zA-Z0-9_/$]{0,60}'),
    'drawer': re.compile(rb'[a-zA-Z0-9_./$]{0,40}[Dd]rawer[a-zA-Z0-9_/$]{0,40}'),
    'apk_magic': re.compile(rb'PK\x03\x04'),
    'dex_magic': re.compile(rb'dex\n03[5-9]'),
}


def scan(path, chunk=1 << 23):
    counters = {k: Counter() for k in PATTERNS}
    offsets = {k: [] for k in PATTERNS}
    with open(path, 'rb') as f:
        base = 0
        while True:
            buf = f.read(chunk)
            if not buf:
                break
            for name, pat in PATTERNS.items():
                for m in pat.finditer(buf):
                    try:
                        s = m.group(0).decode('utf-8')
                    except UnicodeDecodeError:
                        s = repr(m.group(0))
                    counters[name][s] += 1
                    if len(offsets[name]) < 20:
                        offsets[name].append(base + m.start())
            base += len(buf)
    return counters, offsets


def main():
    path = sys.argv[1]
    counters, offsets = scan(path)
    for name in ('apk_magic', 'dex_magic'):
        print('%s: %d hits, first at %s' % (name, len(offsets[name]), offsets[name][:5]))
    for name in ('meizu_pkg', 'launcher_cls', 'desktop_cls', 'drawer'):
        print('\n=== %s (top 40)' % name)
        for s, n in counters[name].most_common(40):
            print('  %6d  %s' % (n, s))


if __name__ == '__main__':
    main()