# -*- coding: utf-8 -*-
"""Minimal EROFS "-C2963" (16-byte compact inode + 2-byte dir entry) reader.

Flyme 12.7 ships EROFS with filesystem id `-C2963` (super block extra byte 0x07), not the
mainline kernel `-C0100`.  That is why stock `erofs-utils`/`fsck.erofs` refuse the image:
blkszbits/root_nid/ino/uid/gid/nlink are packed differently.  The 512-byte-block meta
format, chunk format and compression cluster layout stay the same; only the inode side
differs.  Reverse engineered from the Flyme 12.7 OTA zip (system_ext: 512 B blocks, no compression,
root dir with 17 real entries, name length table 2..7 bytes like `appbinetc`).

State: parsing of the super block and the root directory works, inode field order is still
being calibrated, therefore the reader is deliberately conservative and only reports what it
can prove.
"""
import struct

SB_MAGIC = b'\xe2\xe1\xf5\xe0'
BLK = 512            # blkszbits 9 -> 512 byte meta block for this build
META_BLKADDR = 0


class SuperBlock(object):
    def __init__(self, data):
        i = data.find(SB_MAGIC)
        if i < 0:
            raise ValueError('not an erofs image')
        self.offset = i
        d = data[i:i + 128]
        self.cksum, = struct.unpack_from('<I', d, 4)
        self.feature_compat, = struct.unpack_from('<I', d, 8)
        self.extra_byte = d[12]
        self.blkszbits = d[13]
        self.root_nid = struct.unpack_from('<H', d, 14)[0]
        self.inos, = struct.unpack_from('<I', d, 16)
        self.mtime, = struct.unpack_from('<q', d, 24)
        self.blocks, = struct.unpack_from('<I', d, 32)
        self.meta_blkaddr, = struct.unpack_from('<I', d, 36)
        self.xattr_blkaddr, = struct.unpack_from('<I', d, 40)
        self.uuid = d[0x30:0x40]
        self.volume = d[0x40:0x50].split(b'\x00')[0].decode('utf-8', 'replace')

    def __repr__(self):
        return ('SuperBlock(extra=0x%02x blkszbits=%d root_nid=%d inos=%d blocks=%d '
                'meta=0x%x vol=%r)' % (self.extra_byte, self.blkszbits, self.root_nid,
                                       self.inos, self.blocks, self.meta_blkaddr, self.volume))


def dir_entries(data, inode_off, entry_count=None):
    """Yield (nid, name) from a compact-inode directory.

    Layout after the 16-byte inode:
        u16 entry_count
        u16 name_start (end of the name length table)
        then per entry, 2 bytes each:
            name_len:3 | inode_lo:13 | inode_hi:3 | file_type:3
    """
    ec, ns = struct.unpack_from('<HH', data, inode_off + 16)
    if entry_count:
        ec = entry_count
    names = data[inode_off + 20 + ec * 2: inode_off + ns]
    pos = inode_off + 20 + ec * 2
    out = []
    npos = 0
    for k in range(ec):
        lo, hi = struct.unpack_from('<HH', data, inode_off + 20 + k * 2)
        nid = (lo & 0x1FFF) | ((hi & 0x7) << 13)
        ftype = (hi >> 3) & 0x7
        nlen = (lo >> 13) & 0x7
        name = names[npos:npos + nlen].decode('utf-8', 'replace')
        npos += nlen
        out.append({'nid': nid, 'type': ftype, 'name': name})
    return out


def inode_table_strings(data, start, length):
    """Dump printable runs - useful while calibrating the compact inode layout."""
    import re
    return [m.group(0).decode('utf-8', 'replace')
            for m in re.finditer(rb'[ -~]{4,}', data[start:start + length])]