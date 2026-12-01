# 签名与后续升级

`artifacts/ZTCampus-1.0.0.apk` 起的所有正式包都用本机生成的 RSA 2048 位发布密钥签名，
`apksigner verify -v` 实测 **v2=true、v3=true、v1=false**（minSdk 26 时 apksigner 跳过 JAR 签名，
Android 7.0+ 走 v2/v3 校验，属正常）。当前最新版 1.7.5：

```text
证书 SHA-256 : 3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc
公钥 SHA-256 : e112c5df891c253790a3e6d4cce48271da221bfef57de22bf1f981f81b8f5498
```

## 1.7.5 起：debug 包也用发布密钥

`app/build.gradle` 里 `signingConfigs.release` 直接读 `.tools/signing/password.txt`，
并同时赋给 `debug` 与 `release` 两个 buildType。这样：

- `adb install -r` 在 debug ↔ release 之间任意覆盖都成立，不会再报
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match`；
- 不必再 `adb uninstall`，`shared_prefs`（课表缓存、自定义课程、学期、周次）全部保留；
- 两个包的证书 SHA-256 都是下面的发布证书，可互相覆盖。

一键构建 + 覆盖安装：`.\install.ps1`（默认 debug，`-Release` 出 release，`-SkipBuild` 只装）。

命令行直接装也可以：

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s 127.0.0.1:16448 install -r -d app\build\outputs\apk\debug\app-debug.apk
```

> 只有当设备上装的还是**更早的、旧 debug 密钥签的包**（1.7.4 及之前装过的 debug 版）时，
> 仍需卸载一次跨过证书变更；之后就永久可覆盖。

## 手动重签 release（可选）

重签命令（`--ks-pass` 与 `--key-pass` 必须指向两个不同文件，同一个文件会 EOF 报错）：

```powershell
$as = "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\apksigner.bat"
& $as sign --ks .tools\signing\zt-campus-release.jks --ks-key-alias ztcampus `
  --ks-pass file:.tmp\ks.pass --key-pass file:.tmp\key.pass `
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true `
  --out artifacts\ZTCampus-1.7.5.apk app\build\outputs\apk\release\app-release-unsigned.apk
& $as verify -v artifacts\ZTCampus-1.7.5.apk
```

密钥文件位于：

```text
.tools/signing/zt-campus-release.jks
.tools/signing/password.txt
```

该目录不进入源码压缩包，也不应提交到公开仓库。请自行备份这两个文件；丢失后无法用相同身份覆盖升级现有安装包。

密码仅保存在本机工作区，未写入源码、文档或构建日志。正式分发时可把密钥迁移到密码管理器或硬件安全模块。
