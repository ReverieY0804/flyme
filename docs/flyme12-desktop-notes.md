# Flyme 12 固件解包进度与桌面定位（技术笔记）

> 本文件记录**已经验证过的事实**，以及每个结论对应的复现命令。凡是推测都会标注「推测」。

## 1. OTA 容器

| 项目 | 结论 | 复现 |
|---|---|---|
| payload 头 | `CrAU` + u64 version(2) + u64 manifest_size + u32 metadata_sig_size | `flyme_payload.py report <update.zip>` |
| 数据区起点 | **`24 + manifest_size + metadata_sig_size`** = 300 415（不是 24） | `tools/verify_payload_offsets.py` |
| 修正后校验 | 小分区全部 op 的 sha256 与签名 manifest 的 `data_sha256` 一致（223/223） | 同上 |
| 分区数 | 41，动态分区组 `qti_dynamic_partitions`（7 个分区，max 12 880 707 584） | `report` |
| APEX | 44 个 | `report` |

> 通用 `payload_dumper` 之所以对魅族包失败，直接原因就是「数据区起点」这一项。

## 2. op 内容格式（已验证）

每个 op 的 `data_type` 都是 `REPLACE_ZSTD`，实际内容是：

| 实际内容 | 占比 | 处理 |
|---|---|---|
| xz 流（标准头 `fd 37 7a 58 5a 00 …`） | 绝大多数 | `lzma.decompress` 可用 |
| `BZh` 流 | 少数尾部 op | `bz2.decompress` |
| 原始镜像字节 | REPLACE | 直接写入 |

## 3. 单个 op 解出的内容（关键发现）

每个 xz op 解出来**恰好 0x200000 = 2 MiB**，内部是 64 个 32 KiB 槽：

```
+0x000  描述表（16 条 × 16 字节）
+0x400  如果是该分区第一个块：EROFS 超级块  e2 e1 f5 e0
+0x500  EROFS 扩展启动数据：'selinux' / 'u:object_r:...' 字符串表
+0x800  元数据槽字符串：'.', '..', 'app', 'bin', 'etc', 'usr' ...
+0x1000 起：数据槽
```

复现：

```powershell
# chunks 目录由 flyme_payload.py extract 产出，路径按你自己的解包位置填
python tools/calibrate_block_table.py  <chunks>\*.xz
python tools/unpack_flyme_block.py     <chunks>\system_ext_000.xz
```

### 已读出的 EROFS 几何（来自超级块）

| 分区 | blocks(4 KiB) | 约等于 |
|---|---|---|
| system | 1 282 803 | 5.0 GiB |
| product | 456 738 | 1.8 GiB |
| system_ext | 174 180 | 681 MiB |

system_ext 的根目录名长度表（+0x800）可见 17 个目录：`app bin etc firmware framework lib lib64 overlay priv-app usr …`
——**system_ext 里没有桌面 APK**。

## 4. 数据槽的编码（还没打通，但已排除一大批可能）

| 尝试 | 结果 |
|---|---|
| 单层 LZ4（裸块 / 帧） | 失败 |
| 单层 LZMA/LZMA2/zlib 独立解 | 失败（`probe_block_codec.py`） |
| 裸 LZMA2 流（属性字节 0x01） | **能找到大量可解片段**，但解出的是文本消息：`_query`、`command`、`hunked_cb`、`_error` |
| 记录容器 `[u16 长度][负载]` | 两种字节序混用：小端家族负载是文本，大端家族负载以 zstd 魔数开头；最宽松规则覆盖约 20% |
| 块内 ELF carve | `\x7fELF` 命中但 `e_machine` 随机 → 不是可直接切片的 .so |
| 块内嵌 xz 头 | 每块 4+ 个，stub `00 01 69 22 de 36` / `e6 d6 6b 44`，CRC 为 0 |
| 内嵌 xz 的 4 字节校验掩码 | 256 单字节 + 65 536 双字节掩码全试，**全部失败**（`probe_xz_checkmask.py`） |

**推测**：这是 Flyme 自研的「分块 + 差分（delta）+ 固定字典」容器，和经典 Android
`system.new.dat` 的 32 KiB 差分结构同源，但字典和偏移表是魅族私有的。

## 5. 桌面相关字符串（从已解出的块里抓到的真实内容）

一条命令复现全部：`python tools/firmware_progress.py <update.zip>`

在 system 分区前 40 个块里扫到的 `com.meizu.*` / `com/meizu/*`：

```
com.meizu.account.pay                    支付
com.meizu.advertise.proto.*              广告 SDK
com.meizu.common.widget.*                UI 基础库（字符串在 chunk 0，说明前部是 framework 库）
com.meizu.customizecenter.*              主题/自定义中心
com.meizu.customizecenter.frame.modules.systemsetting.*
com.meizu.flyme.weather*                 天气
com.meizu.mstore.launch*                 应用商店
com.meizu.statsapp.v3.simple_crypto_*    统计
```

前 40 个块里**没有桌面（Launcher）包名**，说明 system 分区前段是框架/公共库；
桌面 APK 要么在更靠后的块（测试到 chunk 2500 仍未命中），要么类名被混淆。

另外确认了 `com/meizu/customizecenter/frame/...` 这类字符串所在区域有 **74% 可打印**，
说明这部分是真正的 dex 字符串数据（chunk 4 的 +0x1D4F3 附近），但 chunk 内同时存在
`dex\n035` 头与实际内容错位的情况（头部 file_size 字段是垃圾），**不能按 dex 直接切片**。

## 6. 结论：下一步怎么打通解包

1. 优先路线：**真机 `/system` dump**（`adb shell su -c "dd if=/dev/block/by-name/system"`）——绕开私有压缩。
2. 次优：拿到 Flyme 桌面 APK（应用商店 / 酷安 / 魅族社区导出），直接反编译拿包名与类名。
3. 纯离线攻坚：需要 Flyme 的固定字典。可以从 `vendor_dlkm` 或 update_engine 里找，但要先能解它，属于循环依赖。

## 7. 模块侧的对应设计

| 需求 | 设计 |
|---|---|
| 类名未知 | `LauncherDiscovery`（默认桌面 → 候选包名 → 模糊匹配） |
| 方法签名未知 | `Reflect.findMethod(names[], paramCount)` 前缀搜索 |
| 校准 | `TraceHook` 把真实类名/方法名写进 logcat（`FlymeDesk/TRACE`） |
| 未命中 | 只打一条 `HOOK_SKIP`/警告，不影响桌面运行 |
| 用户覆盖 | 设置页可手填「桌面包名」，无需改代码 |