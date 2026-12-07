# libxposed 模块走 API 102，模块自身代码保持原始类名（框架要通过反射实例化）
-keep class com.flymedesk.module.xposed.** { *; }
-keep class com.flymedesk.module.core.** { *; }
-keep class io.github.libxposed.** { *; }
-dontwarn org.lsposed.**
-dontwarn de.robv.**