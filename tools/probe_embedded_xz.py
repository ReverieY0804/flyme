# -*- coding: utf-8 -*-
"""Follow the container chain inside a decoded Flyme chunk.

Discovery chain (all reproducible on the Flyme 12.7 OTA zip):

  payload.bin
    └─ xz stream                    -> exactly 0x200000 bytes  (one "chunk")
         └─ many embedded xz HEADERS at data-dependent offsets
              fd 37 7a 58 5a 00 <check> 69 22 de 36 | e6 d6 6b 44
              (crc32 == 0, so not a plain byteswap - the stub is transformed)

So one chunk contains an index of embedded xz streams; the CRC seed identifies the
stream family.  This tool locates every embedded header, reports the family, and tries
to decode from each header with the stock xz decoder mid-stream (liblzma supports
concatenated streams only from the block boundary, hence the raw LZMA2 fallback).
"""
import lzma
import sys

XZ = bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00])


def scan(chunk, limit=64):
    out = []
    i = chunk.find(XZ)
    while i >= 0 and len(out) < limit:
        stub = chunk[i + 6:i + 12]
        out.append((i, stub.hex()))
        i = chunk.find(XZ, i + 1)
    return out


def try_decode(chunk, pos):
    blob = chunk[pos:]
    try:
        return 'xz', lzma.decompress(blob)
    except Exception:
        pass
    for start_off in (12, 16, 20, 24):
        for dict_size in (1 << 21, 1 << 22):
            try:
                dec = lzma.LZMADecompressor(format=lzma.FORMAT_RAW,
                                            filters=[{'id': lzma.FILTER_LZMA2,
                                                      'dict_size': dict_size}])
                data = dec.decompress(blob[start_off:])
                if data:
                    return 'lzma2@%d' % start_off, data
            except Exception:
                continue
    return None, None


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == XZ:
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    hits = scan(data)
    print('embedded xz headers: %d' % len(hits))
    families = {}
    for pos, stub in hits:
        families[stub] = families.get(stub, 0) + 1
    for stub, n in sorted(families.items(), key=lambda x: -x[1]):
        print('  stub %s x%d' % (stub, n))
    for pos, stub in hits[:6]:
        kind, out = try_decode(data, pos)
        print('  header at 0x%06x stub %s -> %s %s'
              % (pos, stub, kind, (len(out) if out else None)))


if __name__ == '__main__':
    main(sys.argv[1])