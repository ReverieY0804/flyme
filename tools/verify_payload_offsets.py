# -*- coding: utf-8 -*-
"""Verify the payload data offset against the signed manifest.

Two things are checked:

  1. data section starts at  24 + manifest_size + metadata_sig_size
     (the stock "payload starts at 24" assumption shifts every op by 300 391 bytes on
      the Flyme 12.7 image, which is why generic payload_dumpers fail on Flyme OTAs)
  2. every op's stored bytes hash to the manifest's data_sha256

Usage:  python tools/verify_payload_offsets.py <update.zip> [partition ...]
        (or set FLYME_OTA; see tools/ota_path.py)
"""
import hashlib
import os
import struct
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ota_path import resolve_ota_path  # noqa: E402

MAGIC = b'CrAU'


def read_header(zf):
    with zf.open('payload.bin') as f:
        if f.read(4) != MAGIC:
            raise SystemExit('not a payload')
        version = struct.unpack('>Q', f.read(8))[0]
        manifest_size = struct.unpack('>Q', f.read(8))[0]
        metadata_sig_size = struct.unpack('>I', f.read(4))[0]
    return version, manifest_size, metadata_sig_size


def main():
    zip_path = resolve_ota_path(sys.argv[1:])
    zf = zipfile.ZipFile(zip_path)
    version, msize, sig = read_header(zf)
    data_start = 24 + msize + sig
    print('payload version : %d' % version)
    print('manifest size   : %d' % msize)
    print('metadata sig    : %d' % sig)
    print('data_start      : %d   (stock tools use 24)' % data_start)

    sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    from importlib.util import spec_from_file_location, module_from_spec
    here = os.path.dirname(os.path.abspath(__file__))
    spec = spec_from_file_location('flyme_payload', os.path.join(here, '..', 'flyme_payload.py'))
    fp = module_from_spec(spec)
    spec.loader.exec_module(fp)
    pl = fp.Payload(zip_path)
    assert pl.data_start == data_start, 'parser and verifier disagree'
    # Positional args after the zip path are partition names.
    requested = [a for a in sys.argv[1:] if not a.startswith('-')][1:]
    names = requested or [p['name'] for p in pl.partitions if p['size'] < 100 * 1024 * 1024]
    ok = bad = 0
    for p in pl.partitions:
        if p['name'] not in names:
            continue
        for o in p['ops']:
            data = pl.read_op(o)
            if hashlib.sha256(data).hexdigest() == o['data_sha256'].hex():
                ok += 1
            else:
                bad += 1
    print('verified ops    : %d ok / %d bad' % (ok, bad))
    sys.exit(0 if bad == 0 else 1)


if __name__ == '__main__':
    main()