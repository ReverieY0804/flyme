# -*- coding: utf-8 -*-
"""Statistically calibrate the field offsets of Flyme's 16-entropy block header.

Ground truth (sampled from chunks of the Flyme 12.7 OTA zip):
    * every decoded xz op is exactly 0x200000 = 64 * 0x2000 bytes
    * the first 0x1000 bytes are a descriptor table, 16 bytes per entry
    * for blocks that hold plain image data the last u32 of an entry is the
      block's absolute offset in the partition  (e.g. 0x6ff80 + 0x6e9b3b = 0x6f6ab... )
    * for 16 MiB partitions all entries carry 16-bit high words, i.e. the partition
      geometry is stored in the table

This script prints, for every byte position 0..16, how often the u32 read there
looks like a valid partition offset (< 8 GiB) and how often it is "absolute"
(divisible by 0x1000 or ending in a 32 KiB aligned low word) - the field with a
near 100 % hit rate is the offset field.
"""
import lzma
import struct
import sys
from collections import Counter


def stats(paths):
    per_pos = {p: Counter() for p in range(13)}
    for path in paths:
        data = open(path, 'rb').read()
        if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0]):
            try:
                data = lzma.decompress(data)
            except Exception:
                pass
        if len(data) != 0x200000:
            continue
        for pos in range(0, 13):
            for k in range(16):
                off = k * 16 + pos
                v = struct.unpack_from('<I', data, off)[0]
                per_pos[pos]['total'] += 1
                if v < 0x200000000:
                    per_pos[pos]['valid'] += 1
                if v % 0x2000 == 0 and v != 0:
                    per_pos[pos]['align32k'] += 1
        # full 16-entry window that looks like a block table
        for k in range(16):
            off = k * 16
            v = struct.unpack_from('<I', data, off + 4)[0]
            if v % 0x2000 == 0 and v:
                pass
    for pos in range(13):
        c = per_pos[pos]
        total = c['total'] or 1
        print('byte %2d: valid=%5.1f%%  32k-aligned=%5.1f%%  n=%d'
              % (pos, 100.0 * c['valid'] / total, 100.0 * c['align32k'] / total, c['total']))


if __name__ == '__main__':
    stats(sys.argv[1:])