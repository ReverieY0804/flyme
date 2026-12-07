# -*- coding: utf-8 -*-
"""Decode the EROFS extended-boot "side" data that Flyme embeds in each xz chunk.

We learned from the extracted chunks of the Flyme 12.7 OTA zip:

  * every xz op decodes to exactly 2 MiB and starts with a fake "chunk descriptor"
        +0  u32  type-ish   (0x00010622 / 0x00010422 / 0x00010012 / 0x00010000)
        +4  u32  something  (payload is literally zstd-magic ^ this value)
        +8  u32  0x00100013 / 0x0008001b / 0x0004000c ...
  * chunk #0 of the first chunk of a partition carries a real EROFS superblock at the end of
    its 256-byte slot, followed by the side data
  * in that side data, entries are [u16 type][u16 size][payload]; type 0x0007 is
    "selinux" with a 15-byte context string, and later entries look like
    [u16 type][u16 size][data] with sizes that carry the same 0x??00 low byte pattern as
    the super block fields (side list is a compressed string table).
"""
import struct

EROFS_SB = bytes([0xE2, 0xE1, 0xF5, 0xE0])


def find_sb(chunk):
    i = chunk.find(EROFS_SB)
    return i if i >= 0 else None


def sb_fields(chunk, at):
    f = struct.unpack_from('<IIIIIIIIIIIIII', chunk, at)
    names = ('magic', 'cksum', 'feature_compat', 'blkszbits', 'sb_extslots', 'root_nid',
             'inos', 'build_time', 'build_time_nsec', 'blocks', 'meta_blkaddr',
             'xattr_blkaddr', 'uuid_low', 'uuid_high')
    out = dict(zip(names, f))
    out['uuid'] = chunk[at + 0x30:at + 0x40].hex()
    out['volume_name'] = chunk[at + 0x40:at + 0x50].split(b'\x00')[0].decode('utf-8', 'replace')
    comps = struct.unpack_from('<HH', chunk, at + 0x50)
    out['lz4_max_distance'] = comps[0]
    out['extra_devices'] = comps[1]
    out['side_size'] = struct.unpack_from('<Q', chunk, at + 0x24)[0]
    return out


def side_entries(chunk, sb_at, limit=64):
    """Yield (type, size, bytes) from the extended boot area."""
    side_size = struct.unpack_from('<Q', chunk, sb_at + 0x24)[0]
    if not (0 < side_size < 1 << 24):
        return
    pos = sb_at + 0x80
    end = min(len(chunk), sb_at + side_size)
    for _ in range(limit):
        if pos + 4 > end:
            return
        t, s = struct.unpack_from('<HH', chunk, pos)
        if s == 0 or s > 0x1000:
            return
        yield t, s, chunk[pos + 4:pos + 4 + s]
        pos += 4 + s


def describe(chunk):
    at = find_sb(chunk)
    if at is None:
        return {'erofs': False}
    info = {'erofs': True, 'superblock_at': at}
    info.update(sb_fields(chunk, at))
    info['side_entries'] = [(t, s, d[:32].decode('utf-8', 'replace'))
                            for t, s, d in side_entries(chunk, at)]
    return info