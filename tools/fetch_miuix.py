#!/usr/bin/env python3
"""Download and run the 'miuix' LSPosed module APK, then dump its classes/methods
so we can model the new module on a proven Flyme/MIUI desktop-customisation codebase."""
import os
import sys
import re
import subprocess
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
APK = os.path.join(HERE, 'miuix.apk')
URLS = [
    'https://gitee.com/jhc998/miuix/releases/download/v2.9.5/miuix-v2.9.5.apk',
    'https://github.com/jhc998/miuix/releases/latest/download/miuix.apk',
]


def fetch():
    for u in URLS:
        try:
            print('trying', u)
            req = urllib.request.Request(u, headers={'User-Agent': 'Mozilla/5.0'})
            with urllib.request.urlopen(req, timeout=60) as r, open(APK, 'wb') as f:
                f.write(r.read())
            if os.path.getsize(APK) > 100000:
                print('saved', APK, os.path.getsize(APK))
                return True
        except Exception as e:
            print('  failed:', e)
    return False


def dump():
    import zipfile
    sys.path.insert(0, os.path.dirname(HERE))
    from androguard.core.dex import DEX
    z = zipfile.ZipFile(APK)
    for name in z.namelist():
        if not name.endswith('.dex'):
            continue
        d = DEX(z.read(name))
        for c in d.get_classes():
            cn = c.get_name().replace('/', '.')
            if not re.match(r'(Landroidx|Lkotlin|Lkotlinx|Lorg/|Lcom/google|Lokhttp)', cn):
                print('CLASS', cn)
                for m in c.get_methods():
                    print('   ', m.get_access_flags_string(), m.get_name(),
                          m.get_descriptor())


if __name__ == '__main__':
    if not os.path.exists(APK) and not fetch():
        sys.exit(1)
    dump()