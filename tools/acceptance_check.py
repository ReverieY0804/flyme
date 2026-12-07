# -*- coding: utf-8 -*-
"""End-to-end acceptance check for the two module projects.

What it verifies (all offline):
  1. every project file is valid UTF-8 and has **no** BOM (a BOM breaks Groovy)
  2. the Java/XML structure check passes (tools/check_modules.py)
  3. every XML parses
  4. a built APK exists in dist/, its manifest carries
       - the module package name
       - the LSPosed MODULE_SETTINGS category
       - the libxposed XposedProvider authority
     and the entry class ...xposed.ModuleMain is inside a dex
  5. the real Gradle build still succeeds (optional, --build)

Usage:
    python tools/acceptance_check.py            # fast checks
    python tools/acceptance_check.py --build    # also runs build-all.cmd
"""
import os
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DIST = {
    'FlymeDesk': ('dist/FlymeDesk-v0.1.0-debug.apk', 'com.flymedesk.module',
                  'com/flymedesk/module/xposed/ModuleMain'),
    'FlymeTakeover': ('dist/FlymeTakeover-v0.1.0-debug.apk', 'com.flymetakeover.module',
                      'com/flymetakeover/module/xposed/ModuleMain'),
}
SKIP_DIRS = ('.gradle', 'build', '__pycache__', '.idea')
TEXT_EXT = ('.java', '.xml', '.gradle', '.md', '.py', '.properties', '.pro', '.cmd', '.gitignore')


def iter_files():
    for dirpath, dirnames, names in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
        for n in names:
            yield os.path.join(dirpath, n)


def check_encoding():
    bad = []
    for f in iter_files():
        if not f.lower().endswith(TEXT_EXT) and os.path.basename(f) != '.gitignore':
            continue
        raw = open(f, 'rb').read()
        if raw[:3] == b'\xef\xbb\xbf':
            bad.append(('BOM', f))
        try:
            raw.decode('utf-8')
        except UnicodeDecodeError as e:
            bad.append(('not-utf8', f, str(e)))
    return bad


def check_xml():
    import xml.etree.ElementTree as ET
    bad = []
    for f in iter_files():
        if f.endswith('.xml'):
            try:
                ET.parse(f)
            except Exception as e:
                bad.append((f, str(e)))
    return bad


def check_apk(name):
    rel, pkg, entry = DIST[name]
    apk = os.path.join(ROOT, rel)
    if not os.path.exists(apk):
        return ['missing APK: ' + rel]
    problems = []
    z = zipfile.ZipFile(apk)
    if not any(entry.encode() in z.read(n) for n in z.namelist() if n.endswith('.dex')):
        problems.append('%s: entry class %s not in dex' % (name, entry))
    try:
        sys.path.insert(0, os.path.join(ROOT, 'tools'))
        import logging
        import warnings
        logging.disable(logging.CRITICAL)
        warnings.filterwarnings('ignore')
        from androguard.core.axml import AXMLPrinter
        xml = AXMLPrinter(z.read('AndroidManifest.xml')).get_xml().decode('utf-8')
        for needle in ('package="%s"' % pkg,
                       'de.robv.android.xposed.category.MODULE_SETTINGS',
                       'io.github.libxposed.service.XposedProvider'):
            if needle not in xml:
                problems.append('%s: manifest missing %s' % (name, needle))
    except ImportError:
        problems.append('androguard not installed, skipped manifest check')
    return problems


def main():
    build = '--build' in sys.argv
    failures = []

    enc = check_encoding()
    print('[1] encoding: %d problems' % len(enc))
    failures += ['encoding %s' % (p,) for p in enc]

    env = dict(os.environ, PYTHONIOENCODING='utf-8')
    r = subprocess.run([sys.executable, os.path.join(ROOT, 'tools', 'check_modules.py'), ROOT],
                       capture_output=True, text=True, encoding='utf-8', errors='replace', env=env)
    print('[2] structure check: %s' % r.stdout.strip().splitlines()[-1])
    if r.returncode != 0:
        failures.append('structure check failed:\n' + r.stdout)

    xml_bad = check_xml()
    print('[3] xml parse: %d problems' % len(xml_bad))
    failures += ['xml %s' % (x,) for x in xml_bad]

    for name in DIST:
        p = check_apk(name)
        print('[4] %s apk: %d problems' % (name, len(p)))
        failures += p

    if build:
        print('[5] running build-all.cmd ...')
        r = subprocess.run([os.path.join(ROOT, 'build-all.cmd')], shell=True,
                           capture_output=True, text=True, encoding='utf-8', errors='replace',
                           env=dict(os.environ, PYTHONIOENCODING='utf-8', PYTHONUTF8='1'))
        ok = r.returncode == 0 and 'BUILD SUCCESSFUL' in (r.stdout or '')
        print('    build: %s' % ('ok' if ok else 'FAILED'))
        if not ok:
            failures.append('build failed')

    if failures:
        print('\nFAILURES:')
        for f in failures:
            print('  -', f)
        return 1
    print('\nALL CHECKS PASSED')
    return 0


if __name__ == '__main__':
    sys.exit(main())
