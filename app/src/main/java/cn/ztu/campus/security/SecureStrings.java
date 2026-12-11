package cn.ztu.campus.security;

import java.nio.charset.StandardCharsets;

/**
 * 常量池里的字符串保护（1.9.6）。
 *
 * 问题：R8 混淆只改类名/方法名/字段名，**不动字符串常量**。
 * 所以 1.9.5 的 dex 里 `strings classes.dex` 仍然能直接捞到：
 * <pre>
 *   /open/auth/login
 *   /api/schedule/scheduleOfTerm
 *   /api/grade/gradeList
 *   http://mobile.ztu.edu.cn
 * </pre>
 * 逆向的人不用读一行代码，光看常量池就知道这套 App 打了哪些接口、握手怎么走。
 *
 * 做法：把协议路径与主机名以**密文**存进常量池（{@link #B64}），运行时用
 * {@link #s(int)} 解出来。拦不住有决心的人（密钥就在同一份 dex 里），
 * 但把「strings 一把梭」的成本从 30 秒抬到必须读反编译代码、找算法、再还原。
 *
 * 加密方式：XOR + 固定密钥（24 字节）。选 XOR 不是因为它强，
 * 而是因为它**不需要额外依赖、不拖慢启动、且解出来的串不进常量池**。
 * 真正的强度来自「常量池里没有明文」，而不是算法本身。
 *
 * 约束：{@link #B64} 里的下标必须与调用处一致。改这个数组时同步改调用处，
 * 顺序即索引，不要插到中间——那会让后面所有下标错位。
 */
public final class SecureStrings {
    private SecureStrings() {
    }

    /** XOR 密钥；改这里必须同时重新生成下面的 B64。 */
    private static final byte[] KEY = {
            0x5A, 0x7A, 0x43, 0x6D, 0x50, 0x75, 0x73, 0x68,
            0x32, 0x30, 0x32, 0x36, 0x4B, 0x65, 0x79, 0x21,
            0x7A, 0x74, 0x63, 0x61, 0x6D, 0x70, 0x75, 0x73
    };

    /**
     * 密文表（Base64）。每项 = UTF-8 字节 XOR KEY 后再 Base64。
     *
     * 生成方式见 tools/security/gen-strings.py；不要手改。
     */
    private static final String[] B64 = {
            "", // 0
            "Mg43HWpaXAVdUltaLksDVQ9aBgUYXhYd", // 1 http://mobile.ztu.edu.cn
            "NxUhBDwQEhhbb0tSMxw=", // 2 mobileapi_ydxy
            "Mg43HSNPXEdYR0pCZR8NVFQRBxRDExs=", // 3 https://jwxt.ztu.edu.cn
            "Mg43HSNPXEdRUUEYMREMDx8QFk8OHg==", // 4 https://cas.ztu.edu.cn
            "dRY6GDEFIA1ARldEZAkWRhMaXBIIAgMaOR9+", // 5 /lyuapServer/login?service=
            "dQkwAn8ZCgFdRF5ZLAwX", // 6 /sso/lyiotlogin
            "dRUzCD5aAA1RRUBfPxxWQAkNDk4GFQw=", // 7 /open/security/asym/key
            "dRUzCD5aEh1GWB1aJAIQTw==", // 8 /open/auth/login
            "dRUzCD5aEh1GWB1aJAIWVA4=", // 9 /open/auth/logout
            "dRUzCD5aEAdfXV1YZAIcVSoVEBI5GQUA", // 10 /open/common/getPassTips
            "dRszBH8GEABXVEdaLkoNRAgZKg8LHw==", // 11 /api/schedule/termInfo
            "dRszBH8GEABXVEdaLkoNRAgZMwAfERgA", // 12 /api/schedule/termParams
            "dRszBH8GEABXVEdaLkoaTg8GEAQ+FRYHMxUtHg==", // 13 /api/schedule/courseSections
            "dRszBH8GEABXVEdaLkoKQhIRBxQBFToVDh8xAA==", // 14 /api/schedule/scheduleOfTerm
            "dRszBH8GEABXVEdaLkoeRA4zEQAJFTkaKQ4=", // 15 /api/schedule/getGradeList
            "dRszBH8QCwlfH1BTLAwXZAIVDi0EAwE=", // 16 /api/exam/beginExamList
            "dRszBH8QCwlfH1dYLyABQBc4ChIZ", // 17 /api/exam/endExamList
            "dRszBH8SAQlWVR1ROQQdRDYdEBU=", // 18 /api/grade/gradeList
            "dRszBH8bFh9BRFNUZAIcVTQRFBI5ERc=", // 19 /api/newstab/getNewsTab
            "dRszBH8bFh9BRFNUZAIcVTQRFBIhGQYHGAMaNBkx", // 20 /api/newstab/getNewsListByYYID
            "dRszBH8UFwxAVUFFKQoWSlUTBhUkHhwHHhs3DA==", // 21 /api/addressbook/getInitData
            "dRszBH8UFwxAVUFFKQoWSlUTBhUuHBQAKTsnCSIQABtQX11d", // 22 /api/addressbook/getClassAddressbook
            "dRszBH8SFhxnQ1dEHwQbUg==", // 23 /api/getUserTabs
            "Mg43HSNPXEdEAx9XOwxXQhIdDQBAAQ8LI1QgAw==", // 24 https://v3-api.china-qzxy.cn
            "dQ8wCCJaHwdVWVw=", // 25 /user/login
            "dQ8wCCJaAQ1VWUFCLhc4Tx44DAYEHg==", // 26 /user/registerAndLogin
            "dQ8wCCJaBQ1AWVRfKAQNSBUaTAICFBBcPR83", // 27 /user/verification/code/get
            "dRsgDj8AHRwdR1NaJwANDhcbDQQU", // 28 /account/wallet/money
            "dR4mGzkWFkdbXlRZZAgYQg==", // 29 /device/info/mac
            "dRUxCTUHXBxRQHZTPQwaRFUFFgQfCVoBOw4mIiIRFhodRUFfJQI=", // 30 /order/tcpDevice/query/rateOrder/using
            "dRUxCTUHXAleWR1CKBU9RAwdAARCFBoENCgiGTVaAQlGVX1ELwAL", // 31 /order/ali/tcpDevice/downRate/rateOrder
            "dRUxCTUHXBxRQHZTPQwaRFUXDw4eFToBPh8x", // 32 /order/tcpDevice/closeOrder
            "dRUxCTUHXBlHVUBPZAQaQhUBDRVCEhwfNlUvBCMB", // 33 /order/query/account/bill/list
            "IA42", // 34 ztu
            "dRA0CjwNB0dKRFVaZAwXRR8MPAgDGQE+PxQ2QzgBHgQ=", // 35 /jwglxt/xtgl/index_initMenu.html
            "dRA0CjwNB0dRWlFOZAYTQgIrABkpFy0AORBtBSQYHw==", // 36 /jwglxt/cjcx/cjcx_cxDgXscj.html
            "dRA0CjwNB0dZUlFOZB0KShgXGz4OCC0AMRggFRkbFw1KHlpCJgk=", // 37 /jwglxt/kbcx/xskbcx_cxXskbcxIndex.html
            "dRA0CjwNB0dRWlFOZAYTQgIrABk1AxIBORBtBSQYHw==", // 38 /jwglxt/cjcx/cjcx_cxXsgrcj.html
            "dRA0CjwNB0dZUlFOZB0KShgXGz4OCC0APQgoD34dBwVe", // 39 /jwglxt/kbcx/xskbcx_cxXsgrkb.html
            "dRA0CjwNB0dZUlFOZB0KShgXGz4OCCcZOVQrGT0Z", // 40 /jwglxt/kbcx/xskbcx_cxRjc.html
            "dRA0CjwNB0dZUlFOZB0KShgXGz4OCCcAPlQrGT0Z", // 41 /jwglxt/kbcx/xskbcx_cxRsd.html
            "dRA0CjwNB0dZR1VaZA4KQgIrABk1Ax4AIgIKAzQQC0ZaRF9a", // 42 /jwglxt/kwgl/kscx_cxXsksxxIndex.html
            "IA42QzURBkZRXg==", // 43 ztu.edu.cn
            "dAA3GH4QFx0cU1w=", // 44 .ztu.edu.cn
            "MA07GX4PBx0cVVZDZQYX", // 45 jwxt.ztu.edu.cn
            "ORswQyoBBkZXVEcYKAs=", // 46 cas.ztu.edu.cn
            "dRUxCTUHXBxRQHZTPQwaRFUFFgQfCVoXNQ0tPzEBFjpXQ0daPw==", // 47 /order/tcpDevice/query/downRateResult
            "dRUxCTUHXBxRQHZTPQwaRFUXDw4eFToBPh8xQiIQAB1eRB1HPgALWA==", // 48 /order/tcpDevice/closeOrder/result/query
            "dRUxCTUHXAtdXkFDJgA2Ux4REU4fFQYGNg5sHCUQARE=", // 49 /order/consumeOrder/result/query
            "dQoxAjoQEBwdQEdFI0oVSAkA", // 50 /project/push/list
            "dQoxAjoQEBwdWVxQJEoNUxMEDwQ=", // 51 /project/info/triple
            "dRsgDj8AHRwdWVxQJA==", // 52 /account/info
            "dQ8wCCJaAwlBQ0VZOQFWVAoQAhUI", // 53 /user/password/update
            "dQ8wCCJaAwBdXlcZPhUdQA4R", // 54 /user/phone/update
            "dQkmGSQZFgVXXkYZOQAaSRsGBARCABQQMRskCH8ZGhtG", // 55 /settlement/recharge/package/list
            "dQkmGSQZFgVXXkYZOQAaSRsGBARCABQKdRcsCTU=", // 56 /settlement/recharge/pay/mode
            "dQ8wCCJaGgZUXw==", // 57 /user/info
            "dQkmGSQZFgVXXkYZKgkQURsNTBMIEx0SKB0mQjIUHwlcU1c=", // 58 /settlement/alipay/recharge/balance
            "ORIiAzcfGglcVxxPPg4cVRsaBE8OHg==", // 59 changjiang.yuketang.cn
            "LQ00QykAGA1GUVxRZQYX", // 60 www.yuketang.cn
            "dQ0wDCAFXA==", // 61 /wsapp/
            "dRszBH8DQEdeVUFFJAtWQhIRAAoEHg==", // 62 /api/v3/lesson/checkin
            "dRszBH8DQEdRXFNFOBcWThdbDA9AHBAAKRUtQCUFEAdfWVxRZgABQBc=", // 63 /api/v3/classroom/on-lesson-upcoming-exam
            "dRszBH8DQEdeVUFFJAtWUQgREAQDBBQHMxUtQjYQBwta", // 64 /api/v3/lesson/presentation/fetch
            "dRszBH8DQEdeVUFFJAtWUQgbAQ0IHVoSNAk0CCI=", // 65 /api/v3/lesson/problem/answer
            "dRszBH8DQEdHQ1dEZAcYUhMXTggDFho=", // 66 /api/v3/user/basic-info
            "dQogQicQETdeX1VfJQ==", // 67 /pc/web_login
            "dQxxQjEFGkdFVVAZPhYcUxMaBQ4=", // 68 /v2/api/web/userinfo
            "dRszBH8DQEdTQEIZOAYYTw==", // 69 /api/v3/app/scan
            "dRszBH8DQEdeVUFFJAtWTRUXAhUEHxteORImDjscHUdXXFtRIgcQTRMAGg==", // 70 /api/v3/lesson/location-checkin/eligibility
            "dRszBH8DQEdeVUFFJAtWTRUXAhUEHxteORImDjscHUdBRVBbIhE=", // 71 /api/v3/lesson/location-checkin/submit
            "dRszBH8DQEdRXFNFOBcWThdbDA9AHBAAKRUt", // 72 /api/v3/classroom/on-lesson
            "dRszBH8DQEdeVUFFJAtWUQgbAQ0IHVoBPw4xFA==", // 73 /api/v3/lesson/problem/retry
            "Mg8iAzcdFkZLRVlTPwQXRlQXDQ==", // 74 huanghe.yuketang.cn
            "Mg43HSNPXEdTXRxMPxBXRB4BTQIDXxgSMxQ=", // 75 https://am.ztu.edu.cn/main
            "dR4qAzdaJVx+X1VfJQ==", // 76 /ding/V4Login
            "dR4qAzdaJVx+X1VfJScAZRMaBDQeFQc6Pg==", // 77 /ding/V4LoginByDingUserId
            "dQ4mHz0cHQleH1daLgYNUxMXTBQeFQdeKBUsAH0QHw1RREBfKEgNRAgZCg8MHFgAPxsxDjg=", // 78 /terminal/electric/user-room-electric-terminal-search
            "dRszBH8DQkdhREdSLgsNDh0RFzQeFQc2Nh8gGSIcEDpXU1pXOQIcZRsAAg==", // 79 /api/v1/Student/getUserElectricRechargeData
            "OxdtFyQAXQ1WRRxVJQ==", // 80 am.ztu.edu.cn
            "dRszBH8DQEdHQ1dEZAkWRhMaTBEfFVgaNBws", // 81 /api/v3/user/login/pre-info
            "dRszBH8DQEdHQ1dEZAkWRhMa", // 82 /api/v3/user/login
            "dRszBH8DQEdHQ1dEZAYWRR9bEAQDFA==", // 83 /api/v3/user/code/send
            "dRszBH8DQEdHQ1dEZAYWRR9bFQQfGRMK", // 84 /api/v3/user/code/verify
            "dRszBH8DQEdHQ1dEZAkWRhMaTAAdAA==", // 85 /api/v3/user/login/app
            "dQxsDj8AARtXb19TPwRWVAkRET4EHhMc", // 86 /v/course_meta/user_info
            "aEp6XGBDR1EHAQ==", // 87 2091064951
            "Mg43HSNPXEdGRUBfJQJXQhsEFwIFEVsCORYsGDRbEAdfH2Z1KhUNQhIVTQse", // 88 https://turing.captcha.qcloud.com/TCaptcha.js
    };

    /**
     * 解出第 {@code index} 项。
     *
     * 解码失败时返回空串而不是抛异常：这是给「常量表与代码不同步」兜底，
     * 宁可少一个 URL 也不能让 App 起来就崩。
     */
    public static String s(int index) {
        if (index <= 0 || index >= B64.length) return "";
        return decode(B64[index]);
    }

    /** 供生成脚本与单测调用的编码实现（解码逻辑的唯一来源）。 */
    static String decode(String base64) {
        if (base64 == null || base64.isEmpty()) return "";
        try {
            byte[] raw = java.util.Base64.getDecoder().decode(base64);
            byte[] out = new byte[raw.length];
            for (int i = 0; i < raw.length; i++) {
                out[i] = (byte) (raw[i] ^ KEY[i % KEY.length]);
            }
            return new String(out, StandardCharsets.UTF_8);
        } catch (Exception exc) {
            return "";
        }
    }

    /** 供生成脚本使用：明文 → 常量池里那种 Base64 形态。 */
    public static String encode(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        byte[] raw = plain.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[raw.length];
        for (int i = 0; i < raw.length; i++) {
            out[i] = (byte) (raw[i] ^ KEY[i % KEY.length]);
        }
        return java.util.Base64.getEncoder().encodeToString(out);
    }
}
