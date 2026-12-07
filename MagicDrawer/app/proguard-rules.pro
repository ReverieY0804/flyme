# MagicDrawer 目前 minifyEnabled = false，本文件仅作占位与后续开启混淆时使用。
#
# 若今后打开 minifyEnabled，需要保留 LSPosed 入口与反射调用点：
# -keep class com.magic.drawer.xposed.ModuleMain { *; }
# -keep class io.github.libxposed.service.XposedProvider { *; }
#
# 资源与清单由 AGP 自动处理；libxposed API 为 compileOnly，不应出现在 APK 中。