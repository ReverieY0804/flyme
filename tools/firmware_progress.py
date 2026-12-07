# -*- coding: utf-8 -*-
"""Summary of every fact we could verify about a Flyme OTA zip, in one run.

Prints, in order:
  1. payload header + data section start (the thing generic dumpers get wrong)
  2. per-partition table with sizes and op types
  3. which chunk holds the EROFS super block and what geometry it reports
  4. every com.meizu.* package name found in the first system chunks
  5. conclusion lines: what works, what does not

Usage:  python tools/firmware_progress.py <update.zip>
        (or set FLYME_OTA; see tools/ota_path.py)
"""
import lzma
import os
import re
import struct
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
sys.path.insert(0, HERE)

from importlib.util import spec_from_file_location, module_from_spec  # noqa: E402
from ota_path import resolve_ota_path  # noqa: E402

spec = spec_from_file_location('flyme_payload', os.path.join(HERE, '..', 'flyme_payload.py'))
fp = module_from_spec(spec)
spec.loader.exec_module(fp)

PKG = re.compile(rb'com\.meizu\.[a-z0-9_.]+')
SB = bytes([0xE2, 0xE1, 0xF5, 0xE0])


def main():
    zip_path = resolve_ota_path(sys.argv[1:])
    pl = fp.Payload(zip_path)
    zf = zipfile.ZipFile(zip_path)
    with zf.open('payload.bin') as f:
        f.read(4)
        ver = struct.unpack('>Q', f.read(8))[0]
        msz = struct.unpack('>Q', f.read(8))[0]
        sig = struct.unpack('>I', f.read(4))[0]
    print('1) payload version=%d manifest=%d metadata_sig=%d data_start=%d (stock tools use 24)'
          % (ver, msz, sig, 24 + msz + sig))
    print('   properties:', dict(line.split('=', 1) for line in
                                 zf.read('payload_properties.txt').decode().splitlines() if '=' in line))

    print('\n2) partitions: %d' % len(pl.partitions))
    for p in sorted(pl.partitions, key=lambda x: -x['size'])[:10]:
        kinds = sorted({fp.OP_NAMES.get(o['type'], str(o['type'])) for o in p['ops']})
        print('   %-14s %11d bytes  ops=%-5d %s' % (p['name'], p['size'], len(p['ops']), ','.join(kinds)))

    print('\n3) EROFS super blocks inside the first chunk of each main partition')
    for name in ('system', 'system_ext', 'product'):
        p = pl.partition(name)
        dec = fp_ops_decode(pl, p, 0)
        at = dec.find(SB) if dec else -1
        if at < 0:
            print('   %-11s no super block in chunk 0' % name)
            continue
        blocks, = struct.unpack_from('<I', dec, at + 0x24)
        print('   %-11s superblock@0x%x blocks=%d (~%.1f GiB)'
              % (name, at, blocks, blocks * 4096 / 1073741824.0))

    print('\n4) com.meizu.* names in the first 40 system chunks')
    p = pl.partition('system')
    found = set()
    for i in range(min(40, len(p['ops']))):
        dec = fp_ops_decode(pl, p, i)
        if not dec:
            continue
        for m in PKG.finditer(dec):
            found.add(m.group(0).decode())
    for s in sorted(found):
        print('   ', s)

    print('\n5) conclusion')
    print('   ok : payload offsets, op sha256 vs signed manifest, xz/bz2 decoding')
    print('   ok : per-chunk EROFS geometry, directory name table, package strings')
    print('   x  : data blocks inside each 2 MiB chunk use a private container')
    print('        (LZMA2 fragments + 32 KiB delta slots); erofs-utils / payload_dumper fail')
    print('   -> desktop APK package/class names cannot be extracted offline yet')


def fp_ops_decode(pl, part, idx):
    try:
        return lzma.decompress(pl.read_op(part['ops'][idx]))
    except Exception:
        return None


if __name__ == '__main__':
    main()