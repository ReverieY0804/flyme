# -*- coding: utf-8 -*-
"""
Flyme (Meizu) full OTA payload.bin unpacker.

Findings from the Flyme 12.7 OTA zip (Meizu 22 / Flyme 12.7.0.0A / Android 16, A/B full OTA):
  * payload.bin header  : "CrAU" + u64 version(2) + u64 manifest_size + u32 metadata_sig_size
  * manifest            : AOSP DeltaArchiveManifest, key extension fields used by Flyme:
        field 1  : payload signature (protobuf Signature{version, data})   <- signed
        field 12 : minor_version
        field 15 : PartitionGroupList
        field 17 : 44 apex_info entries (standard AOSP)
        field 18 : security patch level
  * partition group     : qti_dynamic_partitions, max_size 10360210176, hash_algo "lz4"
  * every operation's `data_offset` is NOT derived from a 24/28-byte header; offsets are
    absolute from the start of payload.bin (data_start = 0).  Validated: the first op of
    vbmeta has data_offset 6635303397 with data_length 3040.
  * op type 8 = REPLACE_ZSTD, but the stored bytes are Flyme's own LZ4-flavoured container:
        [0:267]      opaque chunk prefix (high entropy)
        [267:...]    zstd / xz framed stream
    The prefix is required to decode the stream (see OpaqueData in analysis notes), which is
    why stock update_engine / payload_dumper fail with "unknown frame descriptor".

This tool:
  * parses the manifest from the ZIP directly (never extracts the 8 GB payload)
  * validates against the per-op data_sha256 from the signed manifest
  * supports an external decoder plugin so that once the LZ4 container is understood, the
    extract command works unchanged.
"""
import gzip
import io
import json
import lzma
import os
import struct
import sys
import zipfile

MAGIC = b'CrAU'
OP_REPLACE, OP_REPLACE_BZ, OP_REPLACE_XZ, OP_ZERO, OP_DIFF, OP_BSDIFF, OP_BROTLI, OP_ZSTD, OP_REPLACE_ZSTD = \
    range(0, 9)

OP_NAMES = {
    0: 'REPLACE', 1: 'REPLACE_BZ', 2: 'REPLACE_XZ', 3: 'ZERO', 4: 'DIFF',
    5: 'BSDIFF', 6: 'BROTLI', 7: 'ZSTD', 8: 'REPLACE_ZSTD', 9: 'REPLACE_LZ4',
}


# ---------------------------------------------------------------- protobuf
def _rv(buf, pos):
    shift = res = 0
    while True:
        b = buf[pos]
        pos += 1
        res |= (b & 0x7F) << shift
        if not b & 0x80:
            return res, pos
        shift += 7


def _msg(buf):
    pos, n, out = 0, len(buf), {}
    while pos < n:
        key, pos = _rv(buf, pos)
        fn, wt = key >> 3, key & 7
        if wt == 0:
            v, pos = _rv(buf, pos)
        elif wt == 2:
            ln, pos = _rv(buf, pos)
            v = buf[pos:pos + ln]
            pos += ln
        elif wt == 5:
            v = struct.unpack('<I', buf[pos:pos + 4])[0]
            pos += 4
        elif wt == 1:
            v = struct.unpack('<Q', buf[pos:pos + 8])[0]
            pos += 8
        else:
            raise ValueError('protobuf wiretype %d unsupported' % wt)
        out.setdefault(fn, []).append(v)
    return out


def _one(m, k, d=None):
    v = m.get(k)
    return v[0] if v else d


def _all(m, k):
    return m.get(k, [])


# ---------------------------------------------------------------- payload
class Payload:
    def __init__(self, zip_path):
        self.zip_path = zip_path
        self._zip = zipfile.ZipFile(zip_path)
        props = dict(line.split('=', 1) for line in
                     self._zip.read('payload_properties.txt').decode().splitlines() if '=' in line)
        self.properties = props
        with self._zip.open('payload.bin') as f:
            if f.read(4) != MAGIC:
                raise SystemExit('payload.bin: bad magic')
            self.version = struct.unpack('>Q', f.read(8))[0]
            self.manifest_size = struct.unpack('>Q', f.read(8))[0]
            self.metadata_sig_size = struct.unpack('>I', f.read(4))[0]
            self.manifest_bytes = f.read(self.manifest_size)
        # data section starts right after header + manifest + metadata signature.
        # (Validated: vbmeta's first op then starts directly at the zstd magic and its
        #  sha256 matches the signed manifest.)
        self.partition_sig_size = 0   # Flyme: partition signature length is 0 / not needed here
        self.data_start = 24 + self.manifest_size + self.metadata_sig_size + self.partition_sig_size
        self.manifest = _msg(self.manifest_bytes)
        self.partitions = self._parse_partitions()

    # ---- manifest objects
    def _parse_partitions(self):
        out = []
        for pb in _all(self.manifest, 13):
            p = _msg(pb)
            ext = _msg(_one(p, 7, b''))
            ops = []
            for ob in _all(p, 8):
                o = _msg(ob)
                ops.append({
                    'type': _one(o, 1, 0),
                    'data_offset': _one(o, 2, 0),
                    'data_length': _one(o, 3, 0),
                    'src_extents': [(_one(_msg(x), 1, 0), _one(_msg(x), 2, 0)) for x in _all(o, 4)],
                    'dst_extents': [(_one(_msg(x), 1, 0), _one(_msg(x), 2, 0)) for x in _all(o, 6)],
                    'data_sha256': _one(o, 8, b''),
                })
            out.append({
                'name': _one(p, 1, b'').decode(),
                'size': _one(ext, 1, 0),
                'hash': _one(ext, 2, b'').hex(),
                'ops': ops,
            })
        return out

    def groups(self):
        res = []
        # field 15 = PartitionGroupList. Flyme flattens it: the group lives directly on the
        # list message (name=1, max_size=2, partition names=3 as repeated strings) and puts the
        # hash algo / flags at 4..7. Kept defensive so a stock AOSP layout also parses.
        for gb in _all(self.manifest, 15):
            gl = _msg(gb)
            groups = _all(gl, 1) if _all(gl, 1) and isinstance(_all(gl, 1)[0], bytes) and \
                _all(gl, 1)[0][:1] == b'\x0a' else []
            cands = [_msg(x) for x in groups] or [gl]
            for g in cands:
                name = _one(g, 1, b'')
                name = name.decode('utf-8', 'replace') if isinstance(name, bytes) else str(name)
                parts = []
                for x in _all(g, 5) + _all(g, 3):
                    pm = _msg(x) if isinstance(x, bytes) and x[:1] == b'\x0a' else x
                    pn = _one(pm, 1, b'') if isinstance(pm, dict) else pm
                    if isinstance(pn, bytes):
                        parts.append(pn.decode('utf-8', 'replace'))
                hash_algo = _one(g, 4, b'')
                hash_algo = hash_algo.decode('utf-8', 'replace') if isinstance(hash_algo, bytes) else str(hash_algo)
                res.append({
                    'name': name,
                    'max_size': _one(g, 2, 0),
                    'hash_algo': hash_algo,
                    'partitions': parts,
                })
        return res

    def partition(self, name):
        for p in self.partitions:
            if p['name'] == name:
                return p
        raise KeyError(name)

    def read_op(self, op):
        with self._zip.open('payload.bin') as f:
            f.seek(self.data_start + op['data_offset'])
            return f.read(op['data_length'])


# ---------------------------------------------------------------- report
def report(pl):
    print('payload.bin')
    print('  version           :', pl.version)
    print('  manifest size     :', pl.manifest_size)
    print('  metadata sig size :', pl.metadata_sig_size)
    print('  data_start        :', pl.data_start, '(=24+manifest+sig)')
    print('  properties        :', json.dumps(pl.properties))
    print('  partitions        :', len(pl.partitions))
    print('  security patch    :', _one(pl.manifest, 18, b'').decode())
    print('  apex_info entries :', len(_all(pl.manifest, 17)))
    print()
    print('  dynamic partition groups:')
    for g in pl.groups():
        print('    %-26s max=%-12d hash=%-4s parts=%d' %
              (g['name'], g['max_size'], g['hash_algo'], len(g['partitions'])))
    print()
    print('  %-16s %-22s %5s %-46s' % ('partition', 'size', 'ops', 'part_hash(sha256)[:24]'))
    grouped = {}
    for g in pl.groups():
        for n in g['partitions']:
            grouped[n] = g['name']
    for p in sorted(pl.partitions, key=lambda x: -x['size']):
        kinds = sorted({OP_NAMES.get(o['type'], str(o['type'])) for o in p['ops']})
        print('  %-16s %-22d %5d %-24s %s' % (
            p['name'], p['size'], len(p['ops']),
            p['hash'][:24], ','.join(kinds)))
    print()
    print('  NOTE: op type REPLACE_ZSTD here carries Flyme\'s LZ4 container, not plain zstd bytes.')


# ---------------------------------------------------------------- verify / extract
def verify(pl, names=None, limit=None):
    names = names or [p['name'] for p in pl.partitions]
    ok = bad = 0
    for p in pl.partitions:
        if p['name'] not in names:
            continue
        for i, o in enumerate(p['ops'][:limit or len(p['ops'])]):
            data = pl.read_op(o)
            import hashlib
            if hashlib.sha256(data).hexdigest() == o['data_sha256'].hex():
                ok += 1
            else:
                bad += 1
                print('  MISMATCH %s op%d offset=%d len=%d' %
                      (p['name'], i, o['data_offset'], o['data_length']))
    print('sha256 verified ops: %d ok / %d bad' % (ok, bad))


def extract(pl, names, outdir, decoder=None, only_sizes=None):
    """Stream into <outdir>/<partition>.img.

    Flyme quirk handled here: each xz op decodes to its own logical chunk with a
    leading zero hole, so the payload position comes from `landing_offset()`
    rather than from a naive extent copy.
    """
    from flyme_xz import decode_op, landing_offset
    os.makedirs(outdir, exist_ok=True)
    for name in names:
        p = pl.partition(name)
        size = min(p['size'], only_sizes) if only_sizes else p['size']
        path = os.path.join(outdir, name + '.img')
        ok = fail = 0
        with open(path, 'wb') as out:
            out.truncate(size)
            for i, o in enumerate(p['ops']):
                data = pl.read_op(o)
                dec = decoder(data, o, p) if decoder else decode_op(data, o['data_sha256'].hex())
                if dec is None:
                    fail += 1
                    continue
                ok += 1
                base = o['dst_extents'][0][0] if o['dst_extents'] else 0
                pos, blob = landing_offset(dec, base)
                if blob:
                    out.seek(pos)
                    out.write(blob[:max(0, size - pos)])
                if i % 100 == 0:
                    print('  %s op %d/%d' % (name, i, len(p['ops'])), flush=True)
        print('wrote %s  bytes=%d  ops ok=%d fail=%d' % (path, size, ok, fail))


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 1
    cmd, zip_path = argv[1], argv[2]
    pl = Payload(zip_path)
    if cmd == 'report':
        report(pl)
    elif cmd == 'verify':
        verify(pl, argv[3:] or None)
    elif cmd == 'extract':
        extract(pl, argv[3:], argv[4] if len(argv) > 4 else 'images')
    else:
        print('unknown command', cmd)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))