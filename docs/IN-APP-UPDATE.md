# 应用内更新配置说明

> 1.9.14 起支持「App 内检查更新 → 直接下载 → 调起安装」，全程不打开浏览器，
> 界面不出现任何 GitHub 地址。

---

## 一、要改的就一行

在项目根目录创建 `local.properties`（**已在 .gitignore，不会提交**），加两行：

```properties
updateOwner=你的GitHub用户名
updateRepo=zt-campus
```

然后重新构建即可。**不需要改任何 Java 代码。**

> `local.properties` 里通常还有 `sdk.dir=...`，如果是 Android Studio 生成的就保留原内容，只在末尾追加这两行。

---

## 二、不配置会怎样

`updateOwner` 保持默认占位符 `YOUR_GITHUB_NAME` 时：

- 更新检查**完全禁用**，一个网络请求都不发
- R8 会把整段更新代码当死代码删掉（实测 dex 里 `api.github.com` 出现 0 次）
- 「检查更新」按钮点击后提示「已是最新版本」

这个设计是刻意的：**没配置就不该偷偷联网**。

---

## 三、发布新版本的正确姿势

更新检查读的是 GitHub 的 **latest release**，所以关键在于：

### 1. 改版本号

`app/build.gradle`：

```groovy
versionCode 46          // 每次 +1，必须递增
versionName '1.9.15'    // 用户看到的版本号
```

### 2. 出包

```bash
powershell -ExecutionPolicy Bypass -File .\release.ps1
```

### 3. 建 Release（tag 必须是 v开头+版本号）

1. 打开 `https://github.com/你的用户名/zt-campus/releases/new`
2. **Choose a tag** 填 `v1.9.15` → Create new tag
3. 标题填 `昭院通 1.9.15`
4. **Attach binaries** → 上传 `artifacts/ZTCampus-1.9.15.apk`
5. Publish release

### 4. 就完成了

老用户下次打开 App 时会看到更新提示（24 小时检查一次）。

---

## 四、更新提示的完整逻辑

```text
启动 App
  ↓
24 小时内查过？──是──→ 跳过（不联网）
  ↓否
GET api.github.com/repos/{owner}/{repo}/releases/latest
  ↓
解析 tag_name → 取出数字版本（v1.9.15 → 1.9.15）
  ↓
逐段按数字比较：1.9.15 > 1.9.14 ？
  ↓是
弹窗「发现新版本」→ [立即更新] / [以后再说]
  ↓ 立即更新
ProgressDialog 显示百分比 → 下载到 cache/update/
  ↓
检查「安装未知应用」权限 → 没有则引导去系统设置
  ↓
FileProvider 提供 content:// → 调起系统安装器
  ↓
覆盖安装，本地数据（课表/设置/登录态）全部保留
```

### 用户点了「以后再说」

记住这个版本号，**同一版本不再提示**。等发布下一个版本才会再弹。

---

## 五、几个必须知道的细节

### 为什么版本比较不能用字符串

字典序下 `"1.9.9" > "1.9.10"`（因为 `'9' > '1'`），
用字符串比较的话，1.9.9 的用户**永远收不到 1.9.10 的更新提示**。

所以 `VersionCompare.isNewer()` 把版本拆成数字数组逐段比，段数不同时短的补 0。
这块有 9 项单测钉死（`UpdateCheckerTest`）。

### 为什么 APK 要放 Release 而不是仓库里

`*.apk` 和 `artifacts/` 都在 `.gitignore` 里。仓库只放源码，
二进制产物挂 Release——这样仓库只有 3.4MB，而每次发版的 APK 都能长期保留可下载。

### 「安装未知应用」权限

Android 8.0+ 必须让用户手动授权，否则安装器根本不弹。
App 会检测并引导到系统设置页，用户开启后返回即可继续。

这是**系统强制要求**，无法绕过，也不用担心——正常用户都能理解。

### 下载文件的校验

下载完成后会检查文件大小（小于 100KB 判定为失败并删除），
避免半个文件交给安装器导致「解析包时出现问题」。

更严格的方案是校验 SHA-256，但需要在 Release 里额外提供摘要文件，
考虑到 HTTPS 传输本身已有完整性保护，当前够用。

### 更新包在哪

`/data/data/cn.ztu.campus/cache/update/`，每次下载前会清空旧包，不会堆垃圾。

---

## 六、验证清单

发布新版本后，用旧版 App 验证：

- [ ] 打开 App，几秒内弹出「发现新版本 x.x.x」
- [ ] 点「立即更新」，进度条正常推进
- [ ] 下载完成自动调起安装器（首次会要求授权）
- [ ] 安装完成，打开后版本号已更新
- [ ] **登录态还在，课表和自定义课程没丢**

如果没弹提示，检查：

1. `local.properties` 里的 owner/repo 是否填对
2. 是否刚检查过（24 小时内不会重复检查，可在「我的 → 检查更新」手动触发）
3. Release 的 tag 是否是 `v版本号` 格式
4. 是否点过「以后再说」（同一版本被记住了）
