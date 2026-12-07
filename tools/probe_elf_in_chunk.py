# -*- coding: utf-8 -*-
"""Find ELF files inside a decoded Flyme chunk and try to carve them out.

Each xz op of the Flyme 12.7 OTA zip decodes to 2 MiB.  Data blocks of that chunk are *not*
plain image bytes: they carry xz stubs, LZMA2 fragments and text ("command",
"hunked_cb"), which is what compressed and/or offset-shifted payloads look like.
If a block holds a .so, the first bytes still look like an ELF header.

This tool:
  1. scans the chunk for \\x7fELF
  2. for every hit, tries to parse the header with lief
  3. reports e_machine / e_type / section table, i.e. whether the .so is intact
"""
import struct
import sys

ELF = b'\x7fELF'


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0]):
        import lzma
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    hits = []
    i = data.find(ELF)
    while i >= 0:
        hits.append(i)
        i = data.find(ELF, i + 1)
    print('ELF hits: %d at %s' % (len(hits), [hex(h) for h in hits[:10]]))
    try:
        import lief
    except ImportError:
        print('lief not installed, cannot parse headers')
        return
    for off in hits[:8]:
        blob = data[off:]
        try:
            ef = lief.parse(blob)
            if ef is None:
                print('  0x%06x: lief returned None' % off)
                continue
            print('  0x%06x: type=%s machine=%s sections=%d' %
                  (off, ef.header.file_type, ef.header.machine_type,
                   len(ef.sections)))
        except Exception as e:
            print('  0x%06x: parse failed (%s)' % (off, str(e)[:60]))


if __name__ == '__main__':
    main(sys.argv[1])