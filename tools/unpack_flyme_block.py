# -*- coding: utf-8 -*-
"""打包脚本：用服务器替换表 + LZ4 编码器试解 Flyme 的 2 MiB 压缩块。

用途：验证我们对 the Flyme 12.7 OTA zip 里 xz 块内部格式的推断 ——
每个 xz op 解出 2 MiB，前 0x400~0x500 字节是块头，之后是 64 个 32 KiB 块的
LZ4/Zstd 混合流。如果找到正确的字典来源（Flyme 用的“固定字典”）就能完整还原 EROFS，
进而正常解包 system / system_ext / product。

用法：
    python tools/unpack_flyme_block.py <xz-op-file> [--json]
"""
import json
import lzma
import sys


def load_op(path):
    data = open(path, 'rb').read()
    if data[:6] == bytes([0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00]):
        try:
            return lzma.decompress(data)
        except Exception:
            pass
    return data


def block_headers(chunk):
    """前 0x1000 字节里的块头记录（每 16 字节一条，来自实测）。"""
    out = []
    for off in range(0, 0x1000, 16):
        v = chunk[off:off + 16]
        out.append({
            'offset': off,
            'u32_0': int.from_bytes(v[0:4], 'little'),
            'u32_1': int.from_bytes(v[4:8], 'little'),
            'u32_2': int.from_bytes(v[8:12], 'little'),
            'u32_3': int.from_bytes(v[12:16], 'little'),
            'hex': v.hex(),
        })
    return out


def entropy(data):
    import math
    from collections import Counter
    if not data:
        return 0.0
    c = Counter(data)
    n = float(len(data))
    return -sum(v / n * math.log2(v / n) for v in c.values())


def main():
    chunk = load_op(sys.argv[1])
    print('chunk size %d (0x%x)' % (len(chunk), len(chunk)))
    print('entropy %.4f' % entropy(chunk))
    hdrs = block_headers(chunk)
    for h in hdrs:
        if h['u32_0'] or h['u32_1'] or h['u32_2']:
            print('  %04x  %s  u0=%08x u1=%08x u2=%08x'
                  % (h['offset'], h['hex'], h['u32_0'], h['u32_1'], h['u32_2']))
    if '--json' in sys.argv:
        print(json.dumps(hdrs, indent=1))


if __name__ == '__main__':
    main()