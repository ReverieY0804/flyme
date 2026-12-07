# -*- coding: utf-8 -*-
"""Helper for turning a Flyme desktop APK into module calibration values.

The module projects intentionally contain **no hard-coded Flyme class names**, because
the desktop APK could not be extracted from the Flyme 12.7 OTA zip (see docs).  The moment you have
the APK - pulled from a phone, exported from the theme store, or downloaded from a mirror -
run this script and paste the output into the three candidate arrays:

    FlymeDesk/app/src/main/java/com/flymedesk/module/hooks/DrawerHook.java
        DRAWER_CLASSES / GRID_CLASSES / ICON_LABEL_CLASSES

Usage:
    python tools/analyze_launcher_apk.py C:\\path\\to\\FlymeLauncher.apk
"""
import re
import sys
import zipfile

KEYWORDS = {
    'drawer': rb'[A-Za-z0-9_./$]*(?:[Dd]rawer|AllApps|AppGrid)[A-Za-z0-9_/$]*',
    'grid': rb'[A-Za-z0-9_./$]*(?:CellLayout|Grid|Workspace|PageView)[A-Za-z0-9_/$]*',
    'icon': rb'[A-Za-z0-9_./$]*(?:BubbleTextView|IconView|ShortcutIcon|FolderIcon)[A-Za-z0-9_/$]*',
}


def main(path):
    z = zipfile.ZipFile(path)
    manifest = z.read('AndroidManifest.xml')
    print('== manifest size', len(manifest))
    strings = set()
    for n in z.namelist():
        if not n.endswith('.dex'):
            continue
        data = z.read(n)
        # 只做启发式扫描：dex 里的 class descriptor 形如 Lcom/xxx/Yyyy;
        for m in re.finditer(rb'L(com|cn|meizu|flyme)/[A-Za-z0-9_/$]+;', data):
            strings.add(m.group(1).decode() + '/' if False else m.group(0))
        print('   %s: %d class-ish descriptors' % (n, len(strings)))
        break
    text = b'\n'.join(sorted(strings))
    print('\n== launcher package/class hints')
    for name, pat in KEYWORDS.items():
        hits = sorted({m.group(0).decode() for m in re.finditer(pat, text)})
        print('  [%s] %d hits' % (name, len(hits)))
        for h in hits[:20]:
            print('     ', h)
    print('\n下一步：把上面 [drawer]/[grid]/[icon] 里以 Lcom/ 开头的类名去掉 L 和 ; ，'
          '填进 DrawerHook 的三个数组，重新 build 即可。')


if __name__ == '__main__':
    main(sys.argv[1])