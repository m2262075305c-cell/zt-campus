# 热水接口核对表（逐条对照第三方参考源码）

> **规则：热水相关的端点、参数、请求头、响应字段，一律以 \`quzhi-campus-third-party-4.0.0\` 源码为准，
> 不允许按方法名或直觉推测。**
>
> 本表左列是源码文件与行号，右列是昭院通的实现位置。
> 改协议前先查这张表；源码变了就同步改这张表。

源码基准（解压后位置）：

```text
quzhi-campus-third-party-4.0.0/android_hotwater/app/src/main/java/cn/qzxy/hotwater/
├── HotWaterApi.kt          端点与参数
├── HotWaterPayload.kt      余额/消费金额解析
├── QzxyLogin.kt            成功判据、登录与密码
├── RechargeProtocol.kt     充值参数与档位
├── ServerBills.kt          账单解析
├── ServerMessages.kt       消息解析
├── NearbyDevicePayload.kt  绑定校验
└── QrCodeParser.kt         二维码格式
```

---

## 一、端点对照（HotWaterApi.kt）

| 功能 | 源码行 | 源码端点 | 昭院通实现 |
|---|---|---|---|
| 登录 | 104 | `/user/login` | `HotWaterApi.login()` |
| 验证码登录 | 104 | `/user/registerAndLogin` | `HotWaterApi.loginBySms()` |
| 发验证码 | 79 | `/user/verification/code/get` | `HotWaterApi.sendSmsCode()` |
| 用户信息 | 64 | `/user/info` | `HotWaterApi.userInfo()` |
| 项目信息 | 73 | `/project/info/triple` | `HotWaterApi.projectInfo()` |
| 账户信息 | 74 | `/account/info` | `HotWaterApi.accountInfo()` |
| 改密码 | 88 | `/user/password/update` | 暂不提供 |
| 忘记密码 | 88 | `/user/password/forget` | 暂不提供 |
| 换绑手机 | 85 | `/user/phone/update` | 暂不提供 |
| 设备信息 | 105 | `/device/info/mac` | `HotWaterApi.deviceInfo() / deviceInfoForMac()` |
| 余额 | 116 | `/account/wallet/money` | `HotWaterApi.balance()` |
| 使用状态 | 130 | `/order/tcpDevice/query/rateOrder/using` | `HotWaterApi.status()` |
| 开阀 | 135 | `/order/ali/tcpDevice/downRate/rateOrder` | `HotWaterApi.open()` |
| **开阀结果** | 141 | `/order/tcpDevice/query/downRateResult` | `HotWaterApi.openResult(config, orderNo)` |
| 关阀 | 145 | `/order/tcpDevice/closeOrder` | `HotWaterApi.close()` |
| **关阀结果** | 149 | `/order/tcpDevice/closeOrder/result/query` | `HotWaterApi.closeResult(config, orderNo)` |
| **消费结果** | 153 | `/order/consumeOrder/result/query` | `HotWaterApi.consumeResult(config, orderNo)` |
| **消息列表** | 157 | `/project/push/list` | `HotWaterApi.messageList()` |
| 账单 | 166 | `/order/query/account/bill/list` | `HotWaterApi.billList()` |
| **支付方式** | 52 | `/settlement/recharge/pay/mode` | `HotWaterApi.rechargeOptions()` |
| **充值档位** | 55 | `/settlement/recharge/package/list` | `HotWaterApi.rechargePackages()` |
| 创建充值单 | 58 | `/settlement/alipay/recharge/balance` | `HotWaterApi.createRecharge()`，仅在用户确认后调用 |

**加粗的 7 条是 1.9.20 修正的**：1.9.18 按方法名猜的路径全是错的。

---

## 二、参数集对照

| 参数集 | 源码 | 字段 | 昭院通 |
|---|---|---|---|
| `baseQuery` | 287 | projectId, userId, loginCode, accountId, telephone | `baseQuery()` ✓ |
| `buildForm` | 271 | accountId, loginCode, phoneSystem, projectId, snCode, telephone, userId, version (+orderNo) | `buildForm()` ✓ |
| `accountFields` | 92 | projectId, userId, accountId, loginCode, **telPhone**, phoneSystem, **version=6.5.28** | `accountFields()` ✓ |
| `RechargeProtocol.auth` | 30 | projectId, accountId, userId, telephone, **telPhone**, loginCode, phoneSystem, **version=6.5.28** | `rechargeAuth()` ✓ |

> 注意 `accountFields` 用的是 `telPhone`（大写 P）且 version 固定 6.5.28，
> 与 `baseQuery` 的 `telephone` 不同。

---

## 三、请求头（HotWaterApi.kt 301-312）

```text
commonHeaders（所有请求）
  Accept: application/json, text/plain, */*
  User-Agent: Mozilla/5.0 (Linux; Android 14; ...)

accountHeaders（仅这三个端点 + 改密/换绑）
  Config-Project: <projectId>      （可空）
  Config-Keys: module_list,advertise_type,question_list,service_phone_list,banner_list_app,activity_list_app,aliCard_popup_config
```

需要 accountHeaders 的端点：`/project/info/triple`、`/account/info`、`/user/verification/code/get`、
`/user/password/*`、`/user/phone/update`

昭院通实现：`HotWaterApi.getJsonWithAccount()` + `CONFIG_KEYS` 常量。

---

## 四、成功判据（QzxyLogin.kt 232-241）

```kotlin
if (!response.optBoolean("success") || (hasErrorCode && errorCode != 0)) throw ...
```

**昭院通原来的四个页面都没做这个检查**，服务端返回失败时照样解析，于是显示成"暂无数据"，
看起来像功能坏了。1.9.20 加了 `HotWaterActivity.apiError()`，统一判断。

---

## 五、响应字段对照

### 余额（HotWaterPayload.kt balanceYuan）

优先 `accountRealMoneyStr` / `accountMoneyStr` / `balanceMoneyStr` / `realMoneyStr`（**元**），
否则 `accountRealMoney` / `accountMoney`（**毫元**）。
账户弹窗与主页统一使用 `/account/wallet/money`；取不到余额显示“—”，不得把缺省值当成 `0.00`。

### 账单（ServerBills.kt parse）

```kotlin
val array = when (data) {
    is JSONArray -> data
    is JSONObject -> data.optJSONArray("list") ?: data.optJSONArray("records")
}
val bill = item.optJSONObject("consumeBillDTO") ?: item
val date = text(bill, "consumeDate")
val description = text(bill, "description")
val amountMilliYuan = parseAmount(text(bill, "consumeMoney"))
```

要点：data 可能是数组也可能是对象；条目可能包一层 `consumeBillDTO`；
**consumeMoney 是元，不是毫元**（昭院通原来除了 1000，显示成了 1/1000）。
请求参数 `month` 必须是完整的 `yyyy-MM`（例如 `2026-12`），不能只传 `12`。
明细与合计使用 BigDecimal 计算；金额字段缺失或不可解析时显示“—”，合计也不得用 0 冒充。

### 消息（ServerMessages.kt parse）

```kotlin
val rows = payload.optJSONArray("data")     // data 直接是数组
text("pushId") / text("pushTitle") / text("pushTime") / text("pushContent") / text("fullContent")
```

### 充值档位（RechargeProtocol.kt packages）

```kotlin
val data = payload.optJSONArray("data")     // data 直接是数组
row.optLong("typeId") / row.optString("amount") / row.optString("givenMoney")
```

1.9.23 修复了 `rechargeOptions()` 与 `rechargePackages()` 的 SecureStrings 下标写反问题；
两者分别以 56、55 为准，并有 `SecureStringsTest` 固定映射。

### 支付宝充值（RechargeProtocol.kt / MainActivity.kt）

- 仅当支付方式 `data.payWay` 包含 `2` 时开放支付宝；金额只能选服务端合法档位。
- 金额范围为 0.01—10000 元、最多两位小数，归一化后不使用科学计数法。
- 签名仅覆盖 `loginCode`、`payWay=2`、`rechargeMoney`、`telPhone` 四项，
  按此顺序拼接键和值，末尾加 `sign-kailu=`，再取小写 MD5。
- `/settlement/alipay/recharge/balance` 只由用户点击确认后调用一次；不自动重试、不跟随重定向。
- 返回的签名订单串原样交给支付宝官方 `PayTask.payV2()`，不写日志、不落盘、不重复消费。
- 9000 / 8000 / 6001 / 6002 / 4000 / 5000 分别映射成功、处理中、取消、网络异常、失败、重复请求；
  其它或 SDK 异常一律显示结果未知，绝不能谎报失败或成功。
- 无论 SDK 返回什么，都不在本地直接加余额；重新请求 `/account/wallet/money` 核实到账。

### 绑定校验（NearbyDevicePayload.kt parseBinding）

```kotlin
val code = listOf("snCode", "deviceSnCode").firstNotNullOfOrNull { ... }
val name = text(data, "deviceName")
```

要点：**权威设备码取服务端返回的 snCode/deviceSnCode**，不是客户端传进去的那个；
拿不到就报错，不允许推断。

---

## 六、开/关阀流程（HotWaterRepository.kt）

```text
开阀
  openHotWater(config)                         → /order/ali/tcpDevice/downRate/rateOrder
  orderNo = findNestedValue(openResponse, "orderNo")      深度查找，不是取 data
  轮询 5 次，每次间隔 2000ms：
      openResult(config, orderNo)              → /order/tcpDevice/query/downRateResult
      成功判据 isConfirmedOpenResult：
          success == true
          && errorCode == 0
          && data.state == 1
          && data.result == 0
          && data.orderNo 与预期一致

关阀
  closeHotWater(config, orderNo)               → /order/tcpDevice/closeOrder
  轮询 5 次，每次间隔 600ms：
      closeResult(config, orderNo)              → /order/tcpDevice/closeOrder/result/query
      success == true 即视为已确认
```

**昭院通 1.9.19 之前只发一次请求、把 data 当订单号**，既拿不到正确 orderNo 也不确认结果，
表现就是「点了没反应」。1.9.20 按上述流程重写。

### 1.9.22 控制核心补强

1.9.20 虽然接对了端点，但订单仍只存在 Activity 内存中，且关水无论确认与否都会清空。
1.9.22 将控制流程移到 `data/HotWaterRepository.java`：

- 开水取得 orderNo 后先持久化，再轮询开水结果；页面重进会从 `status` 恢复服务端订单。
- `HotWaterSessionStore` 按项目、账号、设备隔离活动订单和待结算记录。
- 关水受理只代表服务端收到请求；关水未确认时保留订单与「重试关热水」动作。
- 关水确认后才清活动订单；`consumeResult` 未返回金额时保留待结算记录，金额显示待同步。
- 消费金额 0 是有效结果，不与「没有返回金额」混用。
- 12 秒恢复宽限期避免刚关闭的订单被旧 status 响应重新恢复；其它新订单不受影响。
- 307 + isOwner=false 显示他人占用；306 / 明确离线字段显示设备离线。
- 同一账号重新登录保留设备和订单；活动订单或未确认关水存在时禁止换设备、换账号。
- Activity 只执行 Result.action，按钮文案与实际操作不会再分叉。

纯 JVM 测试使用内存 Store 和模拟 Remote，不访问学校服务、不触发真实水阀。
真实设备验收仍需覆盖：开水后杀进程重进、关水断网、他人占用、自动关水和登录过期。

---

## 七、改协议时的检查清单

- [ ] 先在源码里找到对应行号，抄端点、参数、header、字段名
- [ ] 更新 \`tools/security/gen-strings.py` 的 STRINGS 表并 \`--patch`
- [ ] 更新本文件
- [ ] 若涉及解析，补 \`data` 的类型（数组 vs 对象）与金额单位（元 vs 毫元）
- [ ] 记得先判 `success`/`errorCode`
