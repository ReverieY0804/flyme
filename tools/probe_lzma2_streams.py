# -*- coding: utf-8 -*-
"""Probe whether raw LZMA2 streams also sit inside a decoded Flyme chunk.

Evidence that made this worth trying:
  chunk = 2 MiB, and 0x8000 + 0x197e78 = 0x19fe78 = 0x200000 - 0x188
  i.e. the useful tail of the chunk is preceded by 16 levels of 32 KiB gaps,
  which is what a "stream + gaps" record layout looks like.

The script scans every 32 KiB slot for a byte that makes liblzma accept a raw LZMA2
stream (0x00..0x03 property bytes are the legal ones) and reports which slots decode
into more than 1 KiB of data.
"""
import lzma
import sys

PROPS = bytes([0x5D, 0x18, 0x10, 0x00, 0x01, 0x02, 0x03])


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0]):
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    hits = 0
    for slot in range(0, len(data), 0x2000):
        win = data[slot:slot + 0x400]
        for k, b in enumerate(win):
            for prop in PROPS:
                if b != prop:
                    continue
                stream = bytes([prop]) + data[slot + k + 1: slot + 0x8000]
                try:
                    dec = lzma.LZMADecompressor(format=lzma.FORMAT_RAW,
                                                filters=[{'id': lzma.FILTER_LZMA2,
                                                          'dict_size': 1 << 22}])
                    out = dec.decompress(stream)
                except Exception:
                    continue
                if len(out) > 1024:
                    print('  slot 0x%06x prop 0x%02x at +0x%x -> %d bytes'
                          % (slot, prop, k, len(out)))
                    print('     head', out[:24].hex())
                    hits += 1
    print('raw LZMA2 streams found:', hits)


if __name__ == '__main__':
    main(sys.argv[1])