# -*- coding: utf-8 -*-
"""把明文协议路径替成 SecureStrings.s(N)（1.9.6 加固）。
只替换**字符串字面量整体**，不做子串替换，避免误伤。"""
from pathlib import Path
import re, io

ROOT = Path(r"D:\学习项目\zt-campus")
SRC = ROOT / "app/src/main/java/cn/ztu/campus"

# 明文 -> 下标（与 tools/security/gen-strings.py 的 STRINGS 对应）
MAP = {
    "/open/common/getPassTips": 10,
    "/open/auth/login": 8,
    "/open/auth/logout": 9,
    "/api/schedule/termInfo": 11,
    "/api/schedule/termParams": 12,
    "/api/schedule/courseSections": 13,
    "/api/schedule/scheduleOfTerm": 14,
    "/api/exam/beginExamList": 16,
    "/api/grade/gradeList": 18,
    "/api/newstab/getNewsListByYYID": 20,
    "/api/newstab/getNewsTab": 19,
    "/api/addressbook/getInitData": 21,
    "/api/addressbook/getClassAddressbook": 22,
    "/api/schedule/getGradeList": 15,
    "/open/security/asym/key": 7,
    "/user/login": 25,
    "/user/registerAndLogin": 26,
    "/user/verification/code/get": 27,
    "/account/wallet/money": 28,
    "/device/info/mac": 29,
    "/order/tcpDevice/query/rateOrder/using": 30,
    "/order/ali/tcpDevice/downRate/rateOrder": 31,
    "/order/tcpDevice/closeOrder": 32,
    "/order/query/account/bill/list": 33,
    "https://v3-api.china-qzxy.cn": 24,
}

FILES = [
    SRC / "net/SchoolApi.java",
    SRC / "net/HotWaterApi.java",
    SRC / "net/Handshake.java",
]

total = 0
for f in FILES:
    if not f.exists():
        print("SKIP missing", f.name)
        continue
    text = f.read_text(encoding="utf-8")
    orig = text
    for plain, idx in sorted(MAP.items(), key=lambda kv: -len(kv[0])):
        # 只换完整的双引号字面量 "xxx"
        needle = '"' + plain + '"'
        repl = "cn.ztu.campus.security.SecureStrings.s(%d)" % idx
        n = text.count(needle)
        if n:
            text = text.replace(needle, repl)
            total += n
            print("%-22s %-46s x%d" % (f.name, plain, n))
    if text != orig:
        f.write_text(text, encoding="utf-8")
print("total replacements:", total)
