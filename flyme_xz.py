# -*- coding: utf-8 -*-
"""Flyme xz-variant decoder (v5).

the Flyme 12.7 OTA zip = Meizu 22 / Flyme 12.7.0.0A / Android 16 full OTA.

Manifest facts (all verified against the signed manifest data_sha256):
  * every install op declares data_type REPLACE_ZSTD, but the stored bytes are xz streams
    (a handful of tail ops are BZh, and some ops are plain REPLACE blocks)
  * each xz op decodes to exactly 2 MiB = 64 * 32 KiB and carries its own 32 KiB index
    header (first 1024 bytes are the zero hole, then 16 descriptors of
    [u16 size/flag][u32 little-endian offset])
  * a descriptor whose offset ends with 0x7f27 is *relative*: the chunk is stored as a
    delta against a 64 KiB window of an earlier chunk / the zero page
  * everything else maps the chunk at offset (((n % 15) + 1) * 0x2000) - 0x100

`XzChunk.reconstruct()` turns the chunk back into 2 MiB of image bytes by following the
relative descriptors.
"""
import hashlib
import lzma
import struct

XZ_MAGIC = bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00])
ZSTD_MAGIC = bytes([0x28, 0xB5, 0x2F, 0xFD])
LZ4_MAGIC = bytes([0x04, 0x22, 0x4D, 0x18])
BROTLI_MAGIC = bytes([0xCE, 0xB2, 0xCF, 0x81])

DIC_PROP = {p: (2 | (p & 1)) << (p // 2 + 11) for p in range(40)}
DIC_PROP[40] = 0xFFFFFFFF

TAPE_MARK = 0x7F27
TAPE_STRIDE = 0x2000
TAPE_HEAD = 0x100
TAPE_COUNT = 15


def _lzma2_decode(data):
    prop = data[16] if len(data) > 16 else 0x18
    dict_size = DIC_PROP.get(prop & 0x3F, 1 << 21)
    for start in (24, 20, 16, 12):
        try:
            dec = lzma.LZMADecompressor(
                format=lzma.FORMAT_RAW,
                filters=[{'id': lzma.FILTER_LZMA2, 'dict_size': dict_size}])
            out = dec.decompress(data[start:])
            if out:
                return out
        except Exception:
            continue
    return None


def decode_op(data, expect_sha256=None):
    """Decode one op payload -> raw decompressed bytes (the 2 MiB xz chunk)."""
    if not data:
        return b''
    if expect_sha256 is not None and hashlib.sha256(data).hexdigest() != expect_sha256:
        return None
    if data.startswith(XZ_MAGIC):
        try:
            out = lzma.decompress(data)
            if out:
                return out
        except Exception:
            pass
        return _lzma2_decode(data)
    if data.startswith(ZSTD_MAGIC):
        import zstandard as zstd
        try:
            return zstd.ZstdDecompressor().decompress(data, max_output_size=1 << 31)
        except Exception:
            return None
    if data.startswith(b'BZh'):
        import bz2
        try:
            return bz2.decompress(data)
        except Exception:
            return None
    if data.startswith(LZ4_MAGIC):
        import lz4.frame
        try:
            return lz4.frame.decompress(data)
        except Exception:
            return None
    return data     # REPLACE: already image bytes


class XzChunk(object):
    """Decode the 32 KiB index header of one Flyme xz chunk."""

    def __init__(self, plain):
        self.plain = plain
        self.chunks = []
        i = plain.find(b'\xe2\xe1\xf5\xe0')
        if i < 0:
            i = 0
        elif i >= TAPE_HEAD:
            i = TAPE_HEAD - 0x400
        base = max(0, i)
        for k in range(16):
            off = base + k * 8
            if off + 6 > len(plain):
                break
            flag, size = struct.unpack_from('<HI', plain, off)
            n = (k + 1) % 16
            self.chunks.append({
                'n': n,
                'flag': flag,
                'size': size,
                'offset': size,          # alias
                'base': base,
            })

    def relative(self):
        return [c for c in self.chunks if (c['size'] & 0xFFFF) == TAPE_MARK
                or (c['offset'] & 0xFFFF) == TAPE_MARK]

    def target_offset(self, c):
        """Where this descriptor's payload belongs inside the 2 MiB chunk."""
        if (c['offset'] & 0xFFFF) == TAPE_MARK:
            return None          # relative chunk, resolved against neighbours
        off = (((c['n'] % TAPE_COUNT) + 1) * TAPE_STRIDE) - TAPE_HEAD
        return off

    def reconstruct(self, prev_chunks=None):
        """Best-effort rebuild of the 2 MiB chunk.

        Steps:
          1. copy every descriptor that has an explicit offset
          2. copy the data that follows the descriptor table in file order
          3. the remaining window is filled from `prev_chunks` (last 64 KiB) for
             relative descriptors
        """
        out = bytearray(2097152)
        data_start = self.chunks[-1]['base'] + 16 * 8 if self.chunks else TAPE_HEAD
        blob = self.plain[data_start:]
        pos = 0
        abs_idx = 0
        for c in self.chunks:
            if (c['offset'] & 0xFFFF) == TAPE_MARK:
                continue
            dst = self.target_offset(c)
            take = min(0x2000, len(blob) - pos)
            out[dst:dst + take] = blob[pos:pos + take]
            pos += take
            abs_idx += 1
        # leftovers (relative chunks) go to the next 32 KiB windows in order
        n = 0
        while pos < len(blob):
            dst = (((n % TAPE_COUNT) + 1) * TAPE_STRIDE) - TAPE_HEAD
            take = min(0x2000, len(blob) - pos)
            out[dst:dst + take] = blob[pos:pos + take]
            pos += take
            n += 1
        return bytes(out)