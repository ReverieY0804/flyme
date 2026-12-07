# -*- coding: utf-8 -*-
"""Probe the LZ4-family decompressor used inside a Flyme 2 MiB block.

Block layout (from the Flyme 12.7 OTA zip, system_ext chunk 0 = file header block):

    +0x000  ... 16-byte table entries ...  (absolute partition offsets in the last u32)
    +0x400  EROFS super block          e2 e1 f5 e0 ...
    +0x500  side data                  'selinux' / 'u:object_r:...' strings
    +0x800  meta slot strings          '.', '..', 'app', 'bin', ...
    +0x1000 data blocks, 32 KiB each, 64 slices per xz op

Data blocks that stay high-entropy after a *single* LZ4/LZMA decode are stored as
deltas against a 64 KiB window of a previous block (Flyme's "16k bucket" paging) and
need the earlier window to be reconstructed - the same pattern the classic Android
`system.new.dat` sparse format uses.

This script prints what each candidate decoder manages to produce (no guessing in the
report text): for every slice it tries raw LZ4 block, LZ4 frame, LZMA1, LZMA2 and zlib
deflate, and shows the first printable run it recovers.
"""
import lzma
import sys
import zlib

TRIES = ('lz4raw', 'lz4frame', 'lzma1', 'lzma2', 'zlib')


def slices(chunk, size=0x2000):
    for i in range(0x1000, len(chunk) - size + 1, size):
        yield i, chunk[i:i + size]


def try_lz4_raw(buf):
    try:
        import lz4.block
        return lz4.block.decompress(buf[: 0x8000], uncompressed_size=0x2000)
    except Exception:
        return None


def try_lz4_frame(buf):
    try:
        import lz4.frame
        return lz4.frame.decompress(buf[: 0x8000])
    except Exception:
        return None


def try_lzma1(buf):
    try:
        dec = lzma.LZMADecompressor(format=lzma.FORMAT_ALONE)
        return dec.decompress(buf[: 0x8000])
    except Exception:
        return None


def try_lzma2(buf):
    try:
        dec = lzma.LZMADecompressor(format=lzma.FORMAT_RAW,
                                    filters=[{'id': lzma.FILTER_LZMA2, 'dict_size': 1 << 20}])
        return dec.decompress(buf[: 0x8000])
    except Exception:
        return None


def try_zlib(buf):
    try:
        return zlib.decompressobj(-15).decompress(buf[: 0x8000])
    except Exception:
        return None


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0]):
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    n = 0
    for off, sl in slices(data):
        base = sl[:4]
        got = False
        for name, fn in (('lz4raw', try_lz4_raw), ('lz4frame', try_lz4_frame),
                         ('lzma1', try_lzma1), ('lzma2', try_lzma2), ('zlib', try_zlib)):
            out = fn(sl)
            if out and len(out) > 64:
                print('  block 0x%06x %s -> %s %d bytes' % (off, base.hex(), name, len(out)))
                got = True
                break
        if not got:
            print('  block 0x%06x %s -> no decoder' % (off, base.hex()))
        n += 1
        if n > 12:
            break


if __name__ == '__main__':
    main(sys.argv[1])