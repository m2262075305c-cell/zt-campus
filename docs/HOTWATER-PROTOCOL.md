# 热水接口核对表（逐条对照官方源码）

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
| 创建充值单 | 58 | `/settlement/alipay/recharge/balance` | **刻意不实现**（会真实扣款） |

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

---

## 七、改协议时的检查清单

- [ ] 先在源码里找到对应行号，抄端点、参数、header、字段名
- [ ] 更新 \`tools/security/gen-strings.py` 的 STRINGS 表并 \`--patch`
- [ ] 更新本文件
- [ ] 若涉及解析，补 \`data` 的类型（数组 vs 对象）与金额单位（元 vs 毫元）
- [ ] 记得先判 `success`/`errorCode`
