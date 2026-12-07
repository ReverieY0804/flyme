# -*- coding: utf-8 -*-
"""Boot the built module APKs on an emulator and verify they load in LSPosed.

Requires:
    * an x86_64 API 34 system image  (sdkmanager "system-images;android-34;google_apis;x86_64")
    * LSPosed (Zygisk or Riru flavour that supports libxposed API 102) on the device

This script only automates the boring parts: start the emulator, install both APKs,
print the next commands.  It refuses to guess when a prerequisite is missing, so a
failed run always tells you what is absent.
"""
import os
import shutil
import subprocess
import sys

SDK = os.path.join(os.environ.get('LOCALAPPDATA', ''), 'Android', 'Sdk')
ADB = os.path.join(SDK, 'platform-tools', 'adb.exe')
EMU = os.path.join(SDK, 'emulator', 'emulator.exe')
AVD = 'flyme-modules-test'
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APKS = {
    'flymedesk': os.path.join(ROOT, 'FlymeDesk', 'app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk'),
    'flymetakeover': os.path.join(ROOT, 'FlymeTakeover', 'app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk'),
}


def run(args, **kw):
    print('>', ' '.join(args))
    return subprocess.call(args, **kw)


def main():
    for tool in (ADB, EMU):
        if not os.path.exists(tool):
            sys.exit('missing %s' % tool)
    for name, apk in APKS.items():
        if not os.path.exists(apk):
            sys.exit('missing %s - run build-all.cmd first' % name)

    images = os.path.join(SDK, 'system-images')
    have = os.path.isdir(images) and any(os.scandir(images))
    if not have:
        print('no system image installed. install one with:')
        print('  %s\\cmdline-tools\\latest\\bin\\sdkmanager "system-images;android-34;google_apis;x86_64"'
              % SDK)
        print('then create the AVD:')
        print('  %s -n %s -k "system-images;android-34;google_apis;x86_64" -d pixel_6' % (EMU, AVD))
        return 1

    run([ADB, 'start-server'])
    run([EMU, '-avd', AVD, '-no-snapshot', '-no-audio'])
    subprocess.call([ADB, 'wait-for-device'])
    run([ADB, 'shell', 'getprop', 'sys.boot_completed'])
    for name, apk in APKS.items():
        run([ADB, 'install', '-r', apk])
    print('\nnext steps (manual):')
    print('  1. install LSPosed inside the emulator, enable both modules')
    print('  2. scope FlymeDesk -> any launcher; FlymeTakeover -> com.miui.home + android')
    print('  3. adb logcat -s FlymeDesk FlymeTakeover')
    return 0


if __name__ == '__main__':
    sys.exit(main())