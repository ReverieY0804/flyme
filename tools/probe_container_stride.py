# -*- coding: utf-8 -*-
"""Locate every container inside a decoded chunk and measure the stride pattern.

Facts gathered so far (all reproducible on the Flyme 12.7 OTA zip):
    every decoded xz op is 0x200000 bytes and contains many
    [u16 length][payload] containers, where the *second* byte family uses a
    big-endian length.  Slot n of a chunk starts at n*0x2000.

This tool:
    1. finds the containers (both endian rules)
    2. prints the first 40 with offset/length/first bytes
    3. reports which container covers the most bytes, and whether the container
       payload is zstd ("\\x28\\xb5\\x2f\\xfd") or text
"""
import lzma
import struct
import sys

ZSTD = bytes([0x28, 0xB5, 0x2F, 0xFD])


def find(data, base=0, limit=0x40000):
    pos = base
    out = []
    while pos + 4 <= len(data) and len(out) < 400:
        lo = struct.unpack_from('<H', data, pos)[0]
        hi = struct.unpack_from('>H', data, pos)[0]
        ln = None
        if 4 <= lo <= len(data) - pos - 4:
            ln = lo
        elif 4 <= hi <= len(data) - pos - 4:
            ln = hi
        if ln is None:
            break
        body = data[pos + 4: pos + 4 + ln]
        # plausibility: printable start or a known magic, otherwise this is noise
        ok = bool(body) and (all(32 <= b < 127 for b in body[:4]) or body[:4] == ZSTD)
        if not ok:
            break
        out.append((pos, ln, body[:4]))
        pos += 4 + ln
    return out


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0]):
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    found = []
    for slot in range(0, len(data), 0x2000):
        recs = find(data, slot)
        if recs:
            found.append((slot, recs))
    print('slots with containers: %d / %d' % (len(found), len(data) // 0x2000))
    for slot, recs in found[:5]:
        print(' slot 0x%06x: %d containers' % (slot, len(recs)))
        for pos, ln, head in recs[:6]:
            kind = 'zstd' if head == ZSTD else repr(head[:6])
            print('    +0x%06x len=%5d %s' % (pos - slot, ln, kind))
    total = sum(4 + ln for _, recs in found for _, ln, _ in recs)
    print('covered bytes: %d / %d (%.1f %%)' % (total, len(data), 100.0 * total / len(data)))


if __name__ == '__main__':
    main(sys.argv[1])