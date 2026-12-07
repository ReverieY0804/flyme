# -*- coding: utf-8 -*-
"""Brute-force the /usr/bin/env -S local prefix length inside a Flyme chunk.

Observation chain:
  * chunk 4 holds real dex string data around +0x1D4F3 (74 % printable)
  * an xz stream header sits at +0x9897B (crc == 0 for all embedded headers)
  * 0x1D4F3 - 0x9897B = -0x7B488  -> the record that would contain the strings
    starts 0x10647 bytes *after* the xz header, i.e. the strings belong to a
    LATER record

If a record is [u16 big-endian length][payload], the payload starts after the
2-byte prefix.  This tool walks the records from the header offset using every
plausible prefix length (0, 2, 4, 6), reports how far each walk gets before the
length becomes implausible, and dumps the recovered printable runs - the run
that reaches the dex string area proves the framing.
"""
import lzma
import re
import struct
import sys

XZ = bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00])


def walk(data, start, prefix, big_endian=True):
    pos = start
    recs = []
    while pos + prefix + 4 <= len(data) and len(recs) < 200:
        raw = data[pos:pos + prefix]
        if not raw:
            break
        ln = int.from_bytes(raw, 'big' if big_endian else 'little')
        if ln < 4 or ln > len(data) - pos:
            break
        body = data[pos + prefix: pos + prefix + ln]
        recs.append((pos, ln, body))
        pos += prefix + ln
    return recs


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == XZ:
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    hs = []
    i = data.find(XZ)
    while i >= 0:
        hs.append(i)
        i = data.find(XZ, i + 1)
    print('headers at', [hex(x) for x in hs[:6]])
    target = 0x1D4F3
    best = None
    for h in hs[:6]:
        for prefix in (0, 2, 4, 6):
            for be in (True, False):
                recs = walk(data, h, prefix, be)
                if not recs:
                    continue
                reach = recs[-1][0] + prefix + recs[-1][1]
                hits = [r for r in recs if r[0] <= target < r[0] + prefix + r[1]]
                txt = sum(1 for _, _, b in recs for c in b if 32 <= c < 127)
                total = sum(len(b) for _, _, b in recs)
                score = (bool(hits), reach)
                print('  hdr 0x%06x prefix=%d %s -> %d recs, reach 0x%06x, printable %.2f%s'
                      % (h, prefix, 'BE' if be else 'LE', len(recs), reach,
                         txt / max(1, total), '  <-- covers dex strings' if hits else ''))
                if best is None or score > best[0]:
                    best = (score, h, prefix, be, recs)
    if best:
        _, h, prefix, be, recs = best
        print('\nbest: header 0x%06x prefix=%d %s, %d records'
              % (h, prefix, 'BE' if be else 'LE', len(recs)))
        for pos, ln, body in recs[:6]:
            run = re.findall(rb'[ -~]{4,}', body)[:3]
            print('   +0x%06x len=%6d %r' % (pos, ln, run))


if __name__ == '__main__':
    main(sys.argv[1])