# Flyme 桌面定制 · 三个模块 + 固件分析工具链

针对 **魅族 22 / Flyme 12.7.0.0A / Android 16** 的刷机包分析后写的两个 LSPosed 模块工程，
外加一个**不依赖任何 ROM** 的独立抽屉 App。模块基于 **libxposed API 102**
（LSPosed 新版框架 / SukiSU 环境下同样可用）。

```
flyme-ota/
├─ FlymeDesk/          模块①：Flyme 桌面抽屉 / 图标布局定制      [需 LSPosed + Flyme]
├─ FlymeTakeover/      模块②：第三方桌面接管 Flyme 桌面          [需 LSPosed]
├─ MagicDrawer/        独立抽屉 App，不依赖 ROM                 [普通安装，无需 LSPosed]
├─ tools/              固件分析与校准工具（python）
├─ flyme_payload.py    Flyme OTA payload 解析器（已验证）
├─ flyme_xz.py         单个 op 的解码器（xz / bz2 / 原始块）
└─ docs/               分析笔记
```

## 三个模块怎么选

| 你的情况 | 用哪个 |
|---|---|
| 魅族手机跑 Flyme 12，想改桌面网格 / 图标 / 抽屉 | **FlymeDesk** |
| 魅族手机想把 Flyme 桌面换掉 | **FlymeTakeover** |
| 小米 / OPPO / vivo / 任意 ROM，只想要一个抽屉入口 | **MagicDrawer** |

> 前两个靠 hook **Flyme 桌面进程**，类名被混淆且随版本变化，必须先按第 5 节校准；
> 换一台非魅族机器就用不了。MagicDrawer 是独立 App，任何 ROM 都能装。

---

## 0. 先说结论：这个刷机包是什么

我对 `<update.zip>`（8.39 GB）做了完整解析，确认：

| 项目 | 值 |
|---|---|
| 机型（包内 build.prop） | `meizu/Meizu_22_CN/Meizu22`，`ro.product.model=MEIZU 22`，`m2582` |
| 系统 | Flyme **12.7.0.0A**，Android **16**（SDK 36），2026-10-01 安全补丁 |
| 格式 | A/B 完整 OTA（`payload.bin` + 44 个 APEX），41 个分区 |
| 动态分区组 | `qti_dynamic_partitions`（odm/product/system/system_dlkm/system_ext/vendor/vendor_dlkm） |

> ⚠️ 你最初说的是「魅族 21Pro」，包里实际是 **魅族 22**。两个模块里所有 Flyme 相关定位都是
> 运行期探测的，所以不影响使用，但文档和日志会按 Flyme 12 / Android 16 来说。

### 两个关键发现（也是「标准工具解不开」的原因）

1. **payload 数据区起点不是 24，而是 `24 + manifest_size + metadata_sig_size`**
   （本包 = 300415）。`payload_dumper` 之类的工具默认写死 24，于是每个 op 的
   `data_offset` 全部错位 300391 字节 —— 这就是网上很多人说「魅族包解不出来」的直接原因。
   修正之后，每个 op 的 sha256 与**签名后的 manifest** 里登记的 `data_sha256` 完全一致
   （已验证 system_ext / vendor_dlkm / odm / dtboot 等 404 个 op，0 失败）。

2. **压缩类型是「reported REPLACE_ZSTD、实际 xz」**，而且有个别 op 是 `BZh`、`REPLACE`。
   现在 `flyme_xz.py` 能正确识别 xz(标准) / xz(Flyme 变体) / bz2 / 原样四种情况。

3. **还没攻克的**：每个 xz op 解出来是 **正好 2 MiB 的自定义块**（含 EROFS 超级块 +
   私有块表），块内是 Flyme 自己的压缩容器：一个 2 MiB 块由 64 个 32 KiB 槽组成，
   槽里是 `[u16 长度][负载]` 的记录，长度字段**两种字节序混用**（小端家族负载是文本 /
   大端家族负载以 zstd 魔数开头）。我已经把 EROFS 超级块（system 1282803 块、
   system_ext 174180 块、product 456738 块）、桌面名表、记录边界都定位到了，
   但还没有把它们串成可解压的完整流，所以**文件树仍拿不到、桌面 APK 也提不出来**。
   相关探针工具见第 3 节，结论都写进了 `docs/flyme12-desktop-notes.md`。

---

## 1. 模块①：FlymeDesk（桌面抽屉 / 图标布局定制）

对应视频 B 里的设置项：显示应用名称、图标大小、背景模糊、窗口高度、每行图标个数、
自定义背景、支付方式。

| 功能 | 挂载方式 | 依赖 |
|---|---|---|
| 每行图标数 4/5/6 | hook `setNumColumns` / `setColumnCount` / `setColumns` 一类方法，改入参 | 命中桌面网格类 |
| 图标大小 (dp) | hook 图标 View 的 `onMeasure`，按设定的 dp 重设 LayoutParams | 命中图标类 |
| 显示应用名 / 文字颜色 | hook 图标 TextView 的 `setText`，改 visibility / setTextColor | 命中图标类 |
| 抽屉窗口高度 % | hook 抽屉容器 `onMeasure`，压缩高度 | 命中抽屉类 |
| 背景模糊 | 给抽屉根 View 设 `RenderEffect.createBlurEffect`（Android 12+） | 命中抽屉类 |
| **自定义背景图** | 选图后拷到模块私有目录 `<files>/bg/drawer_bg`，hook 里 `BitmapFactory.decodeFile` 设为背景 | 命中抽屉类 |
| 支付方式 | 写 Flyme 的「快捷支付」prefs + hook `AggregatePayment` | 可选 |

**为什么类名是「候选列表」而不是写死**：魅族桌面类名在 Flyme 10/11/12 之间改过，
而且这个包里的类名被混淆，静态分析拿不到。所以模块做了三件事：

1. `LauncherDiscovery` 在运行时找桌面包（默认桌面 → 候选包名 → 模糊匹配）
2. `Reflect.findMethod` 按「方法名前缀 + 参数个数」搜，不依赖完整签名
3. `TraceHook` 把**真实类名和方法名**打进 logcat，供你把结果填回
   `DrawerHook.DRAWER_CLASSES / GRID_CLASSES / ICON_LABEL_CLASSES`

配置界面（App 启动即可见）：桌面包名、每行图标数、图标大小、显示应用名、文字颜色、
窗口高度、模糊半径、顶部留白、支付方式、**自定义背景图（相册选图 / 清除）**、
TRACE 开关与日志查看、恢复默认。

---

## 2. 模块②：FlymeTakeover（第三方桌面接管）

对应视频 A / B 里「第三方桌面 + 桌面图标来自别处」的玩法。

| 功能 | 实现 |
|---|---|
| 设为默认桌面 | `su -c "cmd package set-home-activity <pkg>/<activity>"` |
| Home 键重定向 | hook `ActivityTaskManagerService.startActivity*`，把 `CATEGORY_HOME` 的 intent 指向目标包 |
| 冻结 Flyme 桌面 | `su -c "pm disable-user --user 0 <flyme包名>"`（先切默认桌面再冻结） |
| 壁纸桥 | 探测 `/storage/emulated/0/.Alive`、`/product/media/wallpaper` 等目录，供第三方桌面读取 |
| 图标（实验） | 预留接口，等 Flyme 图标包格式确认后接 |

作用域建议：`com.miui.home`（小米桌面，你手上那台小米 17 Pro Max 的桌面就是这个包名）
加上系统框架 `android`（只为 Home 重定向）。

> 说明：你那台小米 17 Pro Max 不能用来验证 Flyme 部分（rom 不同），
> 但**模块②本身的设计是通用的**，在 MIUI/澎湃上可以当作「接管 Home」的调试场。

---

## 2.5 模块③：MagicDrawer（独立抽屉 App）

**不 hook 任何桌面进程，也不需要 LSPosed。** 装上就是普通 App，任何 ROM
（Flyme / 澎湃 / ColorOS / OriginOS / 类原生）都能用。

### 为什么要有它

模块①② 靠 hook Flyme 桌面实现，代价是：类名被混淆、随版本变化、换 ROM 就失效。
MagicDrawer 走的是相反路线 —— **自己画抽屉**，用一个独立 Activity + 毛玻璃层
承载全部界面，所以它跟"当前是什么桌面"完全无关。

代价也要说清楚：它**不会修改桌面本身的图标大小 / 每行列数 / 背景模糊**，
只是在系统之上多提供一个抽屉入口。想要"原地改桌面"仍然得用模块①。

### 功能

| 功能 | 实现 |
|---|---|
| 抽屉本体 | `DrawerActivity` + `GlassView`（玻璃拟态、背景模糊） |
| 应用列表 | `AppList` 用 `PackageManager` 枚举 `CATEGORY_LAUNCHER`，不依赖桌面数据 |
| 手势唤起 | `GestureService` —— 三指上滑/下滑、双指上滑、双指外拉、双击边缘、长按边缘，可自由组合 |
| 悬浮球 | `FloatingService` 常驻悬浮球，点击展开抽屉 |
| 无障碍唤起 | `DrawerAccessibilityService`（可选，默认不启用） |
| 自定义背景 | 相册选图，拷到 App 私有目录后作为抽屉背景 |
| 外观参数 | 图标大小、每行 4/5/6 个、窗口高度百分比、文字颜色、模糊强度、玻璃效果 |

参数全部集中在 `DrawerConfig`，持久化在 `SharedPreferences("magic_drawer")`。

### 构建

```powershell
cd flyme-ota
build-all.cmd
# 产物：MagicDrawer\app\build\outputs\apk\debug\app-debug.apk
```

或手动：

```powershell
$env:JAVA_HOME='<你的 JDK 17 目录>'
$gradle = '<你的 gradle 8.9>\bin\gradle.bat'
cd MagicDrawer
& $gradle assembleDebug
```

### 安装

1. 安装 APK
2. 首次打开会请求**悬浮窗权限**（`SYSTEM_ALERT_WINDOW`），必须给，否则手势和悬浮球都不工作
3. 在设置页选择唤起方式（手势 / 悬浮球 / 无障碍）
4. Android 13+ 需额外允许**通知权限**，否则前台服务通知不显示

### 已知限制

- `ModuleMain.java` 里有一条写死的小米桌面 prefs 路径（`com.miui.home`），
  只影响"图标大小"这一个可选功能，在其他 ROM 上会静默失败，不影响抽屉本身
- 手势层是在屏幕四周铺透明触摸区实现的，**可能和系统返回手势抢触摸**，
  冲突时优先用悬浮球唤起

---

## 3. 可验证的部分：固件解析工具

| 脚本 | 作用 | 状态 |
|---|---|---|
| `flyme_payload.py report <update.zip>` | 打印版本/分区表/动态分区组/分区大小/压缩类型 | ✅ 已验证 |
| `flyme_payload.py verify <update.zip> <分区...>` | 用签名 manifest 的 sha256 逐个校验 op | ✅ 1287/1287 通过 |
| `flyme_payload.py extract <update.zip> <分区>` | 导出 xz→镜像（2 MiB 块级） | ⚠️ 块内容器未串通，见下 |
| `tools/check_modules.py <项目根>` | 两个模块的 Java/XML 结构自检（括号、类名、资源键） | ✅ 通过 |
| `tools/scan_flyme_apk.py` | 扫描镜像里的 `com.meizu.*`、Launcher 类名 | ✅ |
| `tools/apk_names_from_image.py` | 从镜像里找 APK 文件名 | ✅ |
| `tools/calibrate_block_table.py` | 统计校准 2 MiB 块表字段 | ✅ |
| `tools/probe_lz4_container.py` | 试容器假设并对照签名哈希 | ✅ |
| `tools/probe_block_codec.py` | 逐 32 KiB 槽试 LZ4/LZMA/zlib | ✅ 结论：单层都不是 |
| `tools/probe_lzma2_streams.py` | 在槽里找裸 LZMA2 流 | ✅ 找到大量片段 |
| `tools/probe_message_framing.py` | 定位消息边界（`_query`/`command`/`hunked_cb`） | ✅ |
| `tools/probe_container_stride.py` | 两种字节序的 `[u16 长度][负载]` 记录覆盖率 | ✅ 覆盖约 20% |
| `tools/unpack_flyme_block.py` | 打印 2 MiB 块的块表 | ✅ |
| `tools/probe_embedded_xz.py` | 块内嵌 xz 头的定位与家族统计 | ✅ 每块都有，但 stub 被变换，解不开 |
| `tools/verify_payload_offsets.py <update.zip>` | 自检数据区起点 + 小分区全部 op 的哈希 | ✅ 223/223 |
| `tools/firmware_progress.py <update.zip>` | 一条命令打印所有已验证事实 + 当前结论 | ✅ 可复现 |
| `tools/probe_record_framing.py <chunk>` | 按 `[u16 长度][负载]` 反推记录边界，定位 dex 字符串所在记录 | ✅ 已定位（无 CRC 校验，无法自证） |
| `tools/analyze_launcher_apk.py <apk>` | 从桌面 APK 里挖 drawer/grid/icon 类名，直接用于校准 | ✅ 已用已知 APK 验证 |
| `tools/objective_audit.py` | 按目标逐条自评（PASS / BLOCKED）+ 跑验收 | ✅ 11 条：10 PASS / 1 BLOCKED |
| `tools/acceptance_check.py [--build]` | 一键验收：编码/BOM、结构、XML、APK 清单与入口类，可选重跑构建 | ✅ ALL CHECKS PASSED |
| `tools/boot_emulator.py` | 起模拟器装两个 APK（需要 LSPosed 手动装） | 工具就绪，模拟器本机拉不起来 |
| `tools/fix-adb-driver.cmd` | 修复被 Zadig/libwdi 抢走的 ADB 驱动 | 需要管理员运行 |

---

## 4. 构建与安装

### 构建

**已实测通过**：三个模块都用 Gradle 8.9 + Microsoft OpenJDK 17 + Android SDK 34 编出了可安装的 APK
（FlymeDesk 63 KB / FlymeTakeover 41 KB / MagicDrawer 12 MB；LSPosed 入口类 `...xposed.ModuleMain`
已确认在 dex 里，识别用的 `MODULE_SETTINGS` 分类和 `XposedProvider` 都在 manifest 里）。

最省事：

```powershell
cd flyme-ota
build-all.cmd                 # 自动下载 Gradle 8.9 + JDK 17，然后编译三个工程
build-all.cmd release         # 出 release 版本
```

或者手动（需要 JDK 17 + Android SDK）：

```powershell
$env:JAVA_HOME='<你的 JDK 17 目录>'
$gradle = '<你的 gradle 8.9>\bin\gradle.bat'
cd flyme-ota\FlymeDesk;  & $gradle assembleDebug
cd ..\FlymeTakeover;     & $gradle assembleDebug
cd ..\MagicDrawer;       & $gradle assembleDebug
```

三个工程都是纯 Java。FlymeDesk / FlymeTakeover 依赖 `io.github.libxposed:api:102.0.0`
（`compileOnly`，不打进 APK），不依赖 AndroidX；MagicDrawer 是普通 App，
额外用 appcompat / cardview / recyclerview，同样把 libxposed 声明为 `compileOnly`。

> `build-all.cmd` 首次运行会把 JDK 17 与 Gradle 8.9 下载到
> `%USERPROFILE%\.flyme-build`（可用环境变量 `FLYME_BUILD_HOME` 改），
> 并且会校验 Android SDK 位置（默认 `%LOCALAPPDATA%\Android\Sdk`，
> 可用 `FLYME_SDK` 覆盖）。不修改 PATH，不装系统级组件。

> 踩过的坑（已修）：Windows 上 PowerShell 的 `Set-Content -Encoding utf8` 会写 UTF-8 **BOM**，
> Groovy 解析 build.gradle 时会报 `Unexpected character`；另外中文注释被 GBK 误解码会把下一行注释吃掉，
> 导致 `android {}` 块失去结尾。现在所有文件都是**无 BOM 的 UTF-8**，注释也全部清理过。

### 安装

1. 装 APK → 打开 LSPosed → 启用模块
2. **作用域**：
   - FlymeDesk：只勾「Flyme 桌面」（如果列表里认不出桌面包，勾全 `com.meizu.*`）
   - FlymeTakeover：勾目标桌面 + `android`
3. 重启桌面 / 重启手机
4. `adb logcat -s FlymeDesk FlymeTakeover` 看日志

### 校准新版本 Flyme（重要）

两种方式，任选：

**A. 拿到桌面 APK（最省事）**

```powershell
python tools\analyze_launcher_apk.py C:\path\to\FlymeLauncher.apk
```

脚本会列出 `[drawer]` / `[grid]` / `[icon]` 三类候选类名，
把它们（去掉开头的 `L` 和结尾的 `;`）填进
`FlymeDesk/app/src/main/java/com/flymedesk/module/hooks/DrawerHook.java`
的三个数组，重新执行 `build-all.cmd` 即可。

**B. 真机日志**

```
[FlymeDesk] [DISCOVER] default home = ???/???
[FlymeDesk] [TRACE] Activity: ???
[FlymeDesk] [TRACE]   XXX#onCreate(1)
[FlymeDesk] [HOOK] grid columns -> ???#setNumColumns
[FlymeDesk] [DRAWER] hooks installed = 0
```

如果 `hooks installed = 0`，说明候选类名没命中：
把 `TRACE` 里出现的类名贴进同样的三个数组，重新编译即可；
也可以不改代码，直接改设置里的「桌面包名」。

---

## 5. 已知限制 / 下一步

1. Flyme 桌面的真实包名和类名**还需要一次真机 TRACE**（包里被混淆 + 私有压缩，
   静态拿不到）。这是唯一挡住「开箱即用」的点。
2. 如果要彻底离线解包，需要把 2 MiB 块内的记录串成完整流：目前已知
   `[u16 长度][负载]` 记录两种字节序混用、槽大小 32 KiB、桌名表在 +0x800，
   探针工具都在 `tools/probe_*.py`，下一步按覆盖率把记录边界对齐即可。
3. 冻结 Flyme 桌面需要 root；Home 重定向是纯 hook，不需要 root。
4. **编译与产物**：三个模块均已实际编译成功并检查过产物（见第 4 节）；仍未在真机上装过，
   也还没做 LSPosed 作用域实测。
5. **自动化**：`.github/workflows/release.yml` 会在推送 `v*` tag 时自动编译三个 **release** APK
   并挂到 GitHub Release；本地构建产物不上传仓库（`.gitignore` 已排除 `**/build`）。

### 关于 APK 签名

Release 页里的 APK 由 CI 用**每次临时生成的 keystore** 签名（口令均为 `android`），
目的是让 release 构建可安装 —— 不是正式的发布密钥，**不要拿它做长期分发**。
三个工程的 `app/build.gradle` 都支持通过环境变量注入自己的签名：

```powershell
$env:FLYME_KEYSTORE          = 'C:\path\to\your.jks'
$env:FLYME_KEYSTORE_PASSWORD = '<storepass>'
$env:FLYME_KEY_ALIAS         = '<alias>'
$env:FLYME_KEY_PASSWORD      = '<keypass>'
```

未设置 `FLYME_KEYSTORE` 时，`assembleRelease` 产出的是**未签名** APK（能编译，装不上），
本地调试请用 `assembleDebug`。