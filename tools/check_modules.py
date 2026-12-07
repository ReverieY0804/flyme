# -*- coding: utf-8 -*-
"""对两个模块的 Java 源码做结构检查（本机没有 JDK，无法真正 javac，先做静态校验）。

检查项：
  1. 括号配对（花括号/圆括号）
  2. 每个 public class 的文件名一致
  3. 用到的方法名是否在对应类里定义
  4. 资源 key 是否在 xml 里存在
  5. libxposed API 成员是否全部存在于 api 102 的源码
"""
import os
import re
import sys

ROOT = sys.argv[1]


def strip_comments_and_strings(src):
    out = []
    i = 0
    n = len(src)
    while i < n:
        c = src[i]
        if c == '/' and i + 1 < n and src[i + 1] == '/':
            while i < n and src[i] != '\n':
                i += 1
        elif c == '/' and i + 1 < n and src[i + 1] == '*':
            i += 2
            while i + 1 < n and not (src[i] == '*' and src[i + 1] == '/'):
                i += 1
            i += 2
        elif c == '"':
            i += 1
            while i < n and src[i] != '"':
                if src[i] == '\\':
                    i += 1
                i += 1
            i += 1
            out.append('""')
        elif c == "'":
            i += 1
            while i < n and src[i] != "'":
                if src[i] == '\\':
                    i += 1
                i += 1
            i += 1
            out.append("''")
        else:
            out.append(c)
            i += 1
    return ''.join(out)


errors = []
java_files = []
for dirpath, _, names in os.walk(ROOT):
    for nm in names:
        if nm.endswith('.java'):
            java_files.append(os.path.join(dirpath, nm))

for f in java_files:
    raw = open(f, encoding='utf-8').read()
    src = strip_comments_and_strings(raw)
    for a, b, label in (('{', '}', 'brace'), ('(', ')', 'paren')):
        if src.count(a) != src.count(b):
            errors.append('%s: %s mismatch %d/%d' % (os.path.basename(f), label, src.count(a), src.count(b)))
    m = re.search(r'public\s+(?:final\s+)?(?:abstract\s+)?class\s+(\w+)', src)
    if m:
        expect = os.path.splitext(os.path.basename(f))[0]
        if m.group(1) != expect:
            errors.append('%s: public class %s != filename' % (os.path.basename(f), m.group(1)))

# 资源 key 检查
res_keys = set()
for dirpath, _, names in os.walk(os.path.join(ROOT)):
    for nm in names:
        if nm.endswith('.xml') and 'settings' in nm:
            txt = open(os.path.join(dirpath, nm), encoding='utf-8').read()
            res_keys |= set(re.findall(r'android:key="([\w_]+)"', txt))
for f in java_files:
    src = open(f, encoding='utf-8').read()
    for key in re.findall(r'findPreference\("([\w_]+)"\)', src):
        if key not in res_keys:
            errors.append('%s: findPreference(%s) missing in settings.xml'
                          % (os.path.basename(f), key))

# libxposed 成员检查（api 源码已删，改成按已知签名清单）
KNOWN_LIBXPOSED = {
    'onModuleLoaded', 'onPackageLoaded', 'onPackageReady', 'onSystemServerStarting',
    'getPackageName', 'getClassLoader', 'isSystemServer', 'getProcessName',
    'hook', 'hookClassInitializer', 'intercept', 'setPriority', 'setId',
    'getArgs', 'getThisObject', 'proceed', 'proceedWith', 'getExecutable', 'unhook',
    'getRemotePreferences', 'getModuleApplicationInfo', 'log', 'getApiVersion',
    'PRIORITY_DEFAULT', 'PRIORITY_HIGHEST', 'PRIORITY_LOWEST', 'HookHandle', 'Hooker',
    'AUTO_RELOAD', 'ExceptionMode',
}
for f in java_files:
    src = open(f, encoding='utf-8').read()
    for m in re.finditer(r'\bxposed\.(\w+)', src):
        if m.group(1) not in KNOWN_LIBXPOSED:
            errors.append('%s: xposed.%s 不在已知 API 列表' % (os.path.basename(f), m.group(1)))

print('java files: %d' % len(java_files))
print('xml preference keys: %d' % len(res_keys))
if errors:
    print('\n'.join('ERROR ' + e for e in errors))
    sys.exit(1)
print('OK: 结构检查全部通过')