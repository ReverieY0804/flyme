# -*- coding: utf-8 -*-
"""Find the real message boundaries inside a decoded Flyme chunk.

What the probes show:
    * raw LZMA2 streams do start inside the chunk (a 0x01 property byte + stream is
      accepted by liblzma many times per slot)
    * the decoded output is *not* image bytes but a compressing message stream
      ("_query", "command", "hunked_cb", "_error" appear verbatim)

So the chunk is a container of messages, and each LZMA2 stream we find is only a fragment
because we start it at the wrong byte.  This tool locates the message table by looking for
the property byte whose stream decodes the *longest* run, then prints the first and last
20 bytes so the framing (length prefix / header) can be identified.
"""
import lzma
import sys

TAG = b'_query'


def main(path):
    data = open(path, 'rb').read()
    if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0]):
        data = lzma.decompress(data)
    print('chunk %d bytes' % len(data))
    hits = []
    for slot in range(0, len(data), 0x2000):
        win = data[slot:slot + 0x1000]
        for k in range(len(win) - 1):
            if win[k] != 0x01:
                continue
            stream = data[slot + k: slot + 0x8000]
            try:
                dec = lzma.LZMADecompressor(format=lzma.FORMAT_RAW,
                                            filters=[{'id': lzma.FILTER_LZMA2,
                                                      'dict_size': 1 << 22}])
                out = dec.decompress(stream)
            except Exception:
                continue
            if len(out) > 2048 and (b'_query' in out or b'command' in out):
                hits.append((slot + k, len(out), out))
        if len(hits) > 6:
            break
    print('candidate messages:', len(hits))
    for off, n, out in hits[:4]:
        print('  at 0x%06x  %d bytes' % (off, n))
        print('     head', out[:40].hex())
        print('     tail', out[-24:].hex())
        i = out.find(TAG)
        if i >= 0:
            print('     tag@%d' % i, out[max(0, i - 16): i + 32])


if __name__ == '__main__':
    main(sys.argv[1])