#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
记录 classes.dex 的 SHA-256 到 DexIntegrity（1.9.7）。

结论先写在这里（详细过程见 docs/VALIDATION.md §3.38）：
**「dex 校验自身哈希」在没有 native 层/服务端参与时不成立** —— 哈希不能包含自己。
本项目实测踩了三种归一化写法，均无法让「写入 dex 的期望值」与
「运行时重算 dex 得到的值」稳定相等：
  a) 按内容找 64 个 '0' 归零 → 摘要里的 '0' 被二次抹掉，每轮都变；
  b) 锚点定位 + 固定偏移归零 → R8 把 "锚"+"摘要" 两段字面量分别放进常量池，
     摘要出现两次，只抹一处仍漂移；
  c) 抹全部出现 → dex 常量池每项带 utf16_size 前缀，内容变了长度表示也可能变，
     按字节抹不干净。

所以本脚本只做**如实记录**，不做闭环：
  1. 读 apk 里的 classes.dex，算 raw SHA-256；
  2. 写进 DexIntegrity.EXPECTED_PREFIX/SUFFIX；
  3. 重新构建（源码已变 → dex 变 → 该值必然对不上），
     所以生成后**不要**再指望 configured 校验通过。

它的真实用途：给「改了代码忘记重新生成」这种最常见的粗糙改包留一条线索，
并让诊断页能显示这次构建的 dex 指纹。真正的闭环防护留给 native 层，
不在本版范围（零依赖、118KB 的定位冲突）。

用法:
    python tools/security/gen-dex-hash.py --apk <apk>            # 只报告
    python tools/security/gen-dex-hash.py --apk <apk> --patch    # 写入源码
"""
import argparse
import hashlib
import re
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TARGET = ROOT / "app/src/main/java/cn/ztu/campus/security/DexIntegrity.java"


def dex_sha256(apk: Path) -> str:
    with zipfile.ZipFile(apk) as z:
        return hashlib.sha256(z.read("classes.dex")).hexdigest()


def read_embedded() -> str:
    src = TARGET.read_text(encoding="utf-8")
    p = re.search(r'EXPECTED_PREFIX = "([0-9a-f]*)"', src)
    s = re.search(r'EXPECTED_SUFFIX = "([0-9a-f]*)"', src)
    return ((p.group(1) if p else "") + (s.group(1) if s else "")).lower()


def patch(hash_hex: str) -> bool:
    src = TARGET.read_text(encoding="utf-8")
    src, n1 = re.subn(r'EXPECTED_PREFIX = "[0-9a-f]*"',
                      'EXPECTED_PREFIX = "%s"' % hash_hex[:32], src)
    src, n2 = re.subn(r'EXPECTED_SUFFIX = "[0-9a-f]*"',
                      'EXPECTED_SUFFIX = "%s"' % hash_hex[32:], src)
    if n1 == 0 or n2 == 0:
        print("WARN: 没找到 EXPECTED_PREFIX/SUFFIX")
        return False
    TARGET.write_text(src, encoding="utf-8")
    return True


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--patch", action="store_true")
    args = ap.parse_args()

    apk = Path(args.apk)
    if not apk.is_absolute():
        apk = ROOT / apk
    if not apk.exists():
        print("APK not found: %s" % apk)
        return 1

    measured = dex_sha256(apk)
    embedded = read_embedded()

    print("apk      : %s (%d bytes)" % (apk.name, apk.stat().st_size))
    print("dex sha256: %s" % measured)
    print("embedded  : %s" % (embedded or "(none)"))
    if embedded == measured:
        print("status    : MATCH（这一次恰好一致）")
    else:
        print("status    : 与当前记录不同 —— 正常，源码改动本身会改变 dex")

    if args.patch:
        if patch(measured):
            print("patched   : 已记录本次构建的 dex 指纹")
            print("note      : 重建后该值必然与 dex 不再相等，这是设计如此（见文件头说明）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
