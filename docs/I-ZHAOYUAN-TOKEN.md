# i昭院 Access-Token 逆向记录（2026-12-18）

目标：让本 App 的短信发码与登录在完全未登录状态下与 i昭院 一致。

## 结论摘要

- 已成功脱 360 加固：通过 frida-server 在进程内存中扫描 `dex\n035` 并 dump 出明文 DEX
  （17 个，最大 10MB），再用 jadx 反编译出 token 生成代码。
- 已还原 Access-Token 生成算法与字段，但**服务端仍未接受**本 App 的 Token，
  返回 `code=-1 输入手机号不合法`。剩余差异在服务端设备校验，不在加密算法。

## 已还原的官方实现

关键类（反编译自 dump_780ce2764000.dex）：

- `...datautil.netutil.e`：`h()` / `i(boolean)` 组装请求头。
- `...netutil.HeadParamsEntity`：Token JSON 实体，字段仅 8 个：
  `clientVersion, currentTime, deviceId, deviceModel, sessionKey, userId, userType, xxdm`。
- `...baseapp.a.b.a.c`：`i(str,key)=y.d(str, y.a(key))`，即 AES/ECB/PKCS5 + Base64。
- `...framework.util.y`：`a(str)=Base64.decode(str)`，`d()` 为 AES 加密。
- `...work.lifemanager.d.a`：
  - `e(...)` 返回 Hawk 里的 `randomBase64AESKey`（= 握手下发的 AES key）；
  - `d()` 返回 Hawk 里的 `onlyCode`（= Unique-Code）。
- 握手 `...baseapp.a.b.b.b.b`：本地生成 16 字节 AES key（Base64 为 sk），RSA 加密
  `{"sk":<sk>}` 上传；服务端返回密文，用 sk 解出 onlyCode。
  `setRandomBase64AESKey(sk)` + `setOnlyCode(onlyCode)`。
- 发码/登录这类登录前请求走 `h()`：Token **不含 deviceId**，JSON 约 140 字节，
  Base64 后正好 192 字符（与抓包长度一致）。
- 若请求头包含 `userAuthType`，官方改用固定 key `VmxNbUkzTkRBdE5UWmpNaQ==`；
  抓包显示 SendSms 没有该头，所以仍用设备 key。
- `deviceId` 取值：`Settings.Secure.ANDROID_ID`（`r.c(context)`）。

## 本 App 已实现

- `ApiConfig.buildToken()` 未登录时生成与 `h()` 一致的 7 字段 JSON，并用设备 AES key 加密；
- 头部 `Unique-Code`、`AppType: ydxy`、`Content-Type: text/plain` 与官方一致；
- 发码路径 `/open/auth/SendSms`、body `{"phone":...}` 加密方式一致。

## 仍未打通

服务端对 Token 的校验没有通过：即使用官方同款字段、同长度 Token、同一 ANDROID_ID、
同一加密算法，仍回「输入手机号不合法」。推测服务端把手机号与**设备指纹/历史登录绑定**
做了二次校验，而本 App 的设备未在服务端建立账号绑定。

下一步可做：在官方 App 未登录状态下抓取 `/open/auth/SendSms` 的完整原始 Token，
用本机 key 解密对比字段值（需要能拿到 Hawk 明文 key，可能需要 Hook Hawk 的 decrypt）。

---

## 最终打通（2026-12-18 13:46）

用 Frida 在**原生层** Hook libjavacrypto.so / libcrypto.so 的
EVP_EncryptInit_ex 与 EVP_EncryptUpdate（绕开被加固屏蔽的 Java bridge），
直接拿到了加密前的明文。

### Access-Token 明文（冷启动发码，7 字段，无 deviceId）

```json
{"clientVersion":"3.2.0","currentTime":"1797572690904","deviceModel":"2304FPN6DC",
 "sessionKey":"","userId":"","userType":"","xxdm":""}
```

### SendSms body 明文

```json
{"phoneNum":"19533551458"}
```

### loginBySms body 明文（验证码登录）

```json
{"passw":"","schoolId":"ZTXY","userId":"","androidClientVersionCode":"9",
 "checkCode":"0000","city":"","clientVersion":"3.2.0","deviceId":"<ANDROID_ID>",
 "deviceModel":"<Build.MODEL>","deviceType":"1","deviceVersion":"<RELEASE>",
 "imei":"<ANDROID_ID>","latitude":"","longitude":"","phoneNum":"19533551458",
 "province":"","serverApiVersion":"3.2.0"}
```

### 之前一直失败的原因

- 发码 body 用了 phone，服务端只认 phoneNum → 回「输入手机号不合法」
- 验证码登录用了 code，服务端只认 checkCode，且必须带完整设备字段 →
  回「请传入验证码」
- Token 的 xxdm 必须为空串（不是 ztu / ZTXY）

### 验证结果

- 发码：sendSms code=0 请求成功（真实短信到达）
- 验证码登录：错误验证码时服务端返回「验证码不正确」，
  说明 phoneNum / checkCode 与设备字段已被正确解析；真实验证码可正常登录。
