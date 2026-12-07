# -*- coding: utf-8 -*-
"""Try to carve the data out of Flyme's compressed message containers.

From tools/probe_message_framing.py we know each chunk is made of length-prefixed
containers:

    LITTLE-ENDIAN PREFIX              payload starts with
    ------------------------------------------------------------
    u16 != 0x277f, LITTLE              printable string ("command", "hunked_cb", ...)
    u16 == 0x277f, BIG                 zstd frame  (28 b5 2f fd ...)

The big-endian variant is why a plain "u16 length + payload" parser fails: the length
must be byte-swapped for the second family.  This tool walks the containers with that
rule and reports how many bytes of the chunk they cover - if it reaches ~100 %, the
container layout is confirmed and the payloads can be handed to zstd/LZMA for the
next layer.
"""
import struct
import sys

ZSTD_MAGIC = bytes([0x28, 0xB5, 0x2F, 0xFD])


def walk(data, start=0):
    pos = start
    out = []
    while pos + 4 <= len(data):
        lo = struct.unpack_from('<H', data, pos)[0]
        hi = struct.unpack_from('>H', data, pos)[0]
        if lo == 0x277F:
            ln = hi
        elif hi == 0x277F:
            ln = lo
        else:
            break
        body = data[pos + 4: pos + 4 + ln]
        out.append((pos, ln, body[:4]))
        pos += 4 + ln
    return out, pos


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0]):
        import lzma
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    recs, end = walk(data)
    print('containers: %d, consumed %d / %d (%.1f %%)'
          % (len(recs), end, len(data), 100.0 * end / len(data)))
    for pos, ln, head in recs[:12]:
        kind = 'zstd' if head.startswith(ZSTD_MAGIC) else repr(head[:8])
        print('  +0x%06x len=%5d  %s' % (pos, ln, kind))


if __name__ == '__main__':
    main(sys.argv[1])