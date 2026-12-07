# -*- coding: utf-8 -*-
"""Try to recover the string table inside a decoded Flyme chunk.

Fact used: xz stream header bytes 6..7 are the check type (0x0001 = CRC32).  In the
chunks the bytes at +6..+7 are `00 01`, but the CRC32 seed at +8..+11 is 0 - with a
zero seed the 4 check bytes come out as 4 identical bytes, which is what we observe
(`69 22 de 36`, `e6 d6 6b 44`).  So the stored stream is the ordinary xz stream with
its 4 check bytes XOR-masked by a repeating 4-byte pattern.

This tool tries the 256 single-byte and the 65 536 two-byte repeating masks, applies
them to the 4 check bytes, and reports which masks make liblzma accept the stream at a
given offset.  If the mask is constant it can be applied to every embedded stream.
"""
import lzma
import sys

XZ = bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00])


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == XZ:
        data = lzma.decompress(data)
    pos = data.find(XZ)
    print('first embedded header at 0x%06x, stub %s'
          % (pos, data[pos + 6:pos + 12].hex()))
    hits = []
    for span in (1, 2):
        limit = 256 if span == 1 else 65536
        for k in range(limit):
            mask = bytes([(k >> (8 * i)) & 0xFF for i in range(span)])
            blob = bytearray(data[pos:pos + 0x8000])
            for i in range(8, 12):
                blob[i] ^= mask[(i - 8) % span]
            try:
                dec = lzma.LZMADecompressor(format=lzma.FORMAT_XZ)
                out = dec.decompress(bytes(blob))
            except Exception:
                continue
            if out and len(out) > 16:
                hits.append((mask.hex(), len(out), out[:16].hex()))
                print('  mask %s span %d -> %d bytes %s'
                      % (mask.hex(), span, len(out), out[:16].hex()))
        if hits:
            break
    print('masks that decode:', len(hits))


if __name__ == '__main__':
    main(sys.argv[1])