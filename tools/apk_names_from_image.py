# -*- coding: utf-8 -*-
"""Pull APK filenames out of an extracted Flyme system_ext image.

The image keeps EROFS directory entries verbatim, so for every `PK\\x03\\x04` signature we can
read the stored (deflate) entry name.  Unknown headers end with an `AndroidManifest.xml`
entry, which identifies each APK without needing a full ZIP parser.
"""
import re
import sys

LOCAL = b'PK\x03\x04'


def apk_names(path, limit=4000):
    data = open(path, 'rb').read()
    found = []
    for m in re.finditer(re.escape(LOCAL), data):
        off = m.start()
        if off + 30 > len(data):
            continue
        name_len, extra_len = int.from_bytes(data[off + 26:off + 28], 'little'), \
                               int.from_bytes(data[off + 28:off + 30], 'little')
        raw = data[off + 30: off + 30 + name_len]
        try:
            name = raw.decode('utf-8')
        except UnicodeDecodeError:
            continue
        if not re.match(r'[A-Za-z0-9_\-./]+$', name):
            continue
        found.append((off, name))
        if len(found) >= limit:
            break
    return found


def summarise(found):
    apks = []
    seen = set()
    for off, name in found:
        if name.endswith('/AndroidManifest.xml') or name == 'AndroidManifest.xml':
            root = name[: -len('AndroidManifest.xml')]
            if root not in seen:
                seen.add(root)
                apks.append((off, root))
    return apks


if __name__ == '__main__':
    path = sys.argv[1]
    found = apk_names(path)
    print('zip locals: %d' % len(found))
    for off, name in found[:40]:
        print('  %8d  %s' % (off, name))
    print('\nAPKs (manifest seen):')
    for off, root in summarise(found):
        print('  %8d  %s' % (off, root))