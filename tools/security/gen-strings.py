#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成 SecureStrings.B64 常量表（1.9.6）。

用法：
    python tools/security/gen-strings.py          # 打印 Java 片段
    python tools/security/gen-strings.py --patch  # 直接改写 SecureStrings.java

为什么要有这个脚本：常量表顺序即下标，手写必然错位。
所有明文集中在本文件，改协议只改这里再跑一遍。
"""
import base64
import sys
from pathlib import Path

# 与 SecureStrings.KEY 必须逐字节一致
KEY = bytes([
    0x5A, 0x7A, 0x43, 0x6D, 0x50, 0x75, 0x73, 0x68,
    0x32, 0x30, 0x32, 0x36, 0x4B, 0x65, 0x79, 0x21,
    0x7A, 0x74, 0x63, 0x61, 0x6D, 0x70, 0x75, 0x73,
])

# 下标从 1 开始，0 号是空占位。**只许追加，不许插队**。
STRINGS = [
    "",                                     # 0 占位
    "http://mobile.ztu.edu.cn",             # 1  移动平台主机
    "mobileapi_ydxy",                       # 2  接口前缀
    "https://jwxt.ztu.edu.cn",              # 3  教务主机
    "https://cas.ztu.edu.cn",               # 4  统一身份认证主机
    "/lyuapServer/login?service=",          # 5  CAS 登录路径
    "/sso/lyiotlogin",                      # 6  CAS → 教务回跳
    "/open/security/asym/key",              # 7  握手
    "/open/auth/login",                     # 8  登录
    "/open/auth/logout",                    # 9  登出
    "/open/common/getPassTips",             # 10 登录提示
    "/api/schedule/termInfo",               # 11 学期
    "/api/schedule/termParams",             # 12 学期策略
    "/api/schedule/courseSections",         # 13 节次
    "/api/schedule/scheduleOfTerm",         # 14 整学期课表
    "/api/schedule/getGradeList",           # 15 年级字典
    "/api/exam/beginExamList",              # 16 待考
    "/api/exam/endExamList",                # 17 已考
    "/api/grade/gradeList",                 # 18 平台成绩
    "/api/newstab/getNewsTab",              # 19 快讯 tab
    "/api/newstab/getNewsListByYYID",       # 20 快讯列表
    "/api/addressbook/getInitData",         # 21 通讯录结构
    "/api/addressbook/getClassAddressbook", # 22 班级通讯录
    "/api/getUserTabs",                     # 23 导航
    "https://v3-api.china-qzxy.cn",         # 24 趣智校园主机
    "/user/login",                          # 25 热水密码登录
    "/user/registerAndLogin",               # 26 热水验证码登录
    "/user/verification/code/get",          # 27 热水发码
    "/account/wallet/money",                # 28 余额
    "/device/info/mac",                     # 29 设备
    "/order/tcpDevice/query/rateOrder/using",   # 30 使用状态
    "/order/ali/tcpDevice/downRate/rateOrder",  # 31 开阀
    "/order/tcpDevice/closeOrder",          # 32 关阀
    "/order/query/account/bill/list",       # 33 账单
    "ztu",                                  # 34 学校标识
    "/jwglxt/xtgl/index_initMenu.html",     # 35 教务菜单
    "/jwglxt/cjcx/cjcx_cxDgXscj.html",      # 36 成绩表单
    "/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html",   # 37 课表表单
    "/jwglxt/cjcx/cjcx_cxXsgrcj.html",      # 38 成绩数据
    "/jwglxt/kbcx/xskbcx_cxXsgrkb.html",    # 39 课表数据
    "/jwglxt/kbcx/xskbcx_cxRjc.html",       # 40 节次时间
    "/jwglxt/kbcx/xskbcx_cxRsd.html",       # 41 日时段
    "/jwglxt/kwgl/kscx_cxXsksxxIndex.html", # 42 考试查询（1.9.4 修正后的端点）
    "ztu.edu.cn",                           # 43 学校根域名（证书校验/跳转白名单用）
    ".ztu.edu.cn",                          # 44 子域后缀
    "jwxt.ztu.edu.cn",                      # 45 教务主机名（不含 scheme）
    "cas.ztu.edu.cn",                       # 46 统一身份认证主机名
    # ---- 1.9.18/1.9.20：热水补齐（逐条核对趣智校园 4.0.0 HotWaterApi.kt）----
    # 1.9.18 曾按符号名猜了几个路径，全部打错；1.9.20 按官方源码逐条改正。
    "/order/tcpDevice/query/downRateResult",         # 47 开阀结果
    "/order/tcpDevice/closeOrder/result/query",      # 48 关阀结果
    "/order/consumeOrder/result/query",              # 49 消费结果
    "/project/push/list",                            # 50 消息/公告列表
    "/project/info/triple",                          # 51 项目信息
    "/account/info",                                 # 52 账户信息
    "/user/password/update",                         # 53 修改密码
    "/user/phone/update",                            # 54 换绑手机
    "/settlement/recharge/package/list",             # 55 充值档位
    "/settlement/recharge/pay/mode",                 # 56 支付方式
    "/user/info",                                    # 57 用户信息
    "/settlement/alipay/recharge/balance",           # 58 创建支付宝充值订单
]


def enc(plain: str) -> str:
    raw = plain.encode("utf-8")
    out = bytes(b ^ KEY[i % len(KEY)] for i, b in enumerate(raw))
    return base64.b64encode(out).decode("ascii")


def java_block() -> str:
    lines = []
    for i, s in enumerate(STRINGS):
        note = f" // {i} {s}" if s else f" // {i}"
        lines.append(f'            "{enc(s)}",{note}')
    return "\n".join(lines)


def main() -> int:
    root = Path(__file__).resolve().parents[2]
    target = root / "app/src/main/java/cn/ztu/campus/security/SecureStrings.java"

    if "--patch" not in sys.argv:
        print(java_block())
        return 0

    src = target.read_text(encoding="utf-8")
    start = src.index("private static final String[] B64 = {")
    end = src.index("};", start) + 2
    new = "private static final String[] B64 = {\n" + java_block() + "\n    };"
    target.write_text(src[:start] + new + src[end:], encoding="utf-8")
    print(f"patched {target} with {len(STRINGS)} entries")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
