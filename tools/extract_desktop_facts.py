# -*- coding: utf-8 -*-
"""Extract Flyme desktop facts (package / class names) out of a partition's first xz chunk.

Without a working EROFS reader we can still mine the raw chunk:

  * every xz op of the Flyme 12.7 OTA zip decodes to exactly 2 MiB (64 x 32 KiB slots);
    slot #0 of the first op carries:
        [0:0x80]   slot header
        [0x400:]   real EROFS super block (magic e2 e1 f5 e0, blocks = image size)
        [0x500:]   side data string table  ("selinux", "u:object_r:..." )
        [0x800:]   meta-slot strings       (".", "..", "app", "bin", ...)
  * later slots are plain image data, so printable strings there are real paths.

Usage:
  python tools/extract_desktop_facts.py images/system.img_stream (logical image dump)
"""
import re
import sys
from collections import Counter

STR16 = re.compile(rb'[\x20-\x7e]{4,}')
PKG = re.compile(rb'(?:com\.meizu|com\.flyme|com\.android\.launcher)[a-zA-Z0-9_.]{3,60}')
DESKTOP = re.compile(rb'[a-zA-Z0-9_./$]{0,50}(?:[Ll]auncher|[Dd]esktop|[Dd]rawer|HomeFragment|IconCache)'
                     rb'[a-zA-Z0-9_/$]{0,50}')


def main(path):
    data = open(path, 'rb').read()
    print('scanning %s (%.1f MiB)' % (path, len(data) / 1048576.0))
    pk = Counter(m.group(0).decode() for m in PKG.finditer(data))
    ds = Counter(m.group(0).decode() for m in DESKTOP.finditer(data))
    sb = data.find(b'\xe2\xe1\xf5\xe0')
    print('\nEROFS super block at', sb)
    if sb >= 0:
        import struct
        v = struct.unpack_from('<IIIIII', data, sb)
        print('  cksum=%08x feature_compat=%x blkszbits=%d ext_slots=%d root_nid=%d inos=%d'
              % (v[1], v[2] & 0xffff, v[3], v[4], v[5], v[6] if len(v) > 6 else 0))
    print('\n=== com.meizu / com.flyme packages')
    for s, n in pk.most_common(40):
        print('  %5d  %s' % (n, s))
    print('\n=== launcher / desktop / drawer identifiers')
    for s, n in ds.most_common(60):
        print('  %5d  %s' % (n, s))
    print('\n=== .so / apk paths mentioning meizu')
    for m in STR16.finditer(data):
        s = m.group(0)
        if (b'meizu' in s.lower() or b'flyme' in s.lower()) and (b'.so' in s or b'.apk' in s):
            print('  ', s.decode('utf-8', 'replace')[:120])


if __name__ == '__main__':
    main(sys.argv[1])