# -*- coding: utf-8 -*-
"""Probe the Flyme LZ4 dynamic-partition container.

R:\\update.zip is a full A/B OTA whose manifest declares
    PartitionGroupList -> qti_dynamic_partitions, hash_algo = "lz4"
and whose operations are REPLACE_BZ / REPLACE_ZSTD.  Yet every op's stored bytes are
high-entropy and start with an opaque 267-byte prefix followed by a zstd/xz framed
stream, which stock update_engine rejects ("unknown frame descriptor").

This script tests the candidate container layouts and reports which (if any) reproduce
the per-operation data_sha256 from the *signed* manifest, i.e. which one yields real plaintext.

Usage:  python tools/probe_lz4_container.py [update.zip] [partition ...]
        (or set FLYME_OTA; see tools/ota_path.py)
"""
import hashlib
import io
import lzma
import os
import struct
import sys
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ota_path import resolve_ota_path  # noqa: E402

import zstandard as zstd

ZSTD_MAGIC = b'\x28\xb5\x2f\xfd'
LZ4_FRAME_MAGICS = (b'\x04\x22\x4d\x18', b'\x02\x21\x4c\x18')
ZSTD = zstd.ZstdDecompressor()


def sha(b):
    return hashlib.sha256(b).hexdigest()


def try_zstd(data):
    try:
        return ZSTD.decompress(data, max_output_size=1 << 31)
    except Exception:
        try:
            return ZSTD.stream_reader(io.BytesIO(data)).read()
        except Exception:
            return None


def try_all(data):
    out = try_zstd(data)
    if out is not None:
        return 'zstd', out
    for name, fn in (('xz', lzma.decompress),
                     ('brotli', lambda d: __import__('brotli').decompress(d)),
                     ('gzip', lambda d: __import__('gzip').decompress(d)),
                     ('zlib', zlib.decompress)):
        try:
            return name, fn(data)
        except Exception:
            pass
    return None, None


def keystream_per_op(raw):
    """If the first 4 bytes decode to the zstd magic, derive the repeating key."""
    ks = bytes(raw[i] ^ ZSTD_MAGIC[i] for i in range(4))
    return ks


def candidates(raw, tag=''):
    """Yield (label, bytes) candidate decodings of one op payload."""
    # 1. plain
    yield tag + 'plain', raw
    # 2. per-op repeating 4-byte keystream that maps the head onto the zstd magic
    ks = keystream_per_op(raw)
    yield tag + 'xor4(%s)' % ks.hex(), bytes(b ^ ks[i % 4] for i, b in enumerate(raw))
    # 3. same keystream applied only from a fixed offset (prefix stays as-is)
    for off in (4, 24, 28, 256, 267, 272):
        body = bytes(b ^ ks[i % 4] for i, b in enumerate(raw[off:]))
        yield tag + 'xor4@%d(%s)' % (off, ks.hex()), raw[:off] + body
    # 4. the 267-byte prefix is a crypto frame: treat suffix as ciphertext with the prefix
    #    as keystream tail (partial copy)
    pre = raw[:len(raw) - 267]
    tail = raw[-267:]
    yield tag + 'prefix-as-ks', bytes(tail[i % 267] ^ b for i, b in enumerate(pre)) + tail


def main():
    import importlib.util
    import os
    sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
    spec = importlib.util.spec_from_file_location(
        'flyme_payload', os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'flyme_payload.py'))
    fp = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(fp)

    zip_path = resolve_ota_path(sys.argv[1:])
    requested = [a for a in sys.argv[1:] if not a.startswith('-')][1:]
    names = requested or ['vbmeta']
    pl = fp.Payload(zip_path)
    wins = 0
    for name in names:
        part = pl.partition(name)
        print('==', name, 'size', part['size'], 'ops', len(part['ops']))
        for i, op in enumerate(part['ops']):
            raw = pl.read_op(op)
            print('  op%d stored=%d expects->sha256 %s' % (i, len(raw), op['data_sha256'].hex()[:24]))
            for label, cand in candidates(raw, 'op%d:' % i):
                comp, data = try_all(cand)
                if data is None:
                    continue
                h = sha(data)
                hit = h == op['data_sha256'].hex()
                wins += hit
                print('     %-28s -> %s len=%d sha=%s %s'
                      % (label, comp, len(data), h[:24], '*** MATCH ***' if hit else ''))
    print('\nmatches: %d' % wins)


if __name__ == '__main__':
    main()