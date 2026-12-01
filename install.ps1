# 一键：编译 debug → 覆盖安装到模拟器（不再卸载，数据保留）
# 用法：
#   powershell -ExecutionPolicy Bypass -File ".\install.ps1"
#   powershell -ExecutionPolicy Bypass -File ".\install.ps1" -Serial 127.0.0.1:16448
#   powershell -ExecutionPolicy Bypass -File ".\install.ps1" -SkipBuild   # 只装现有 apk
#   powershell -ExecutionPolicy Bypass -File ".\install.ps1" -Release     # 装 release 包（体积更小）
param(
    [string]$Serial = "",
    [switch]$SkipBuild,
    [switch]$Release
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { throw "找不到 adb: $adb" }

if (-not $Serial) {
    $lines = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\sdevice$" }
    if (-not $lines) { throw "没有已连接的设备，请先打开模拟器" }
    $Serial = ($lines[0] -split "\s+")[0]
}
Write-Host "设备: $Serial" -ForegroundColor Cyan

if (-not $SkipBuild) {
    if (-not $env:JAVA_HOME) {
        $candidate = Join-Path $root ".tools\jdk17\jdk-17.0.21.1+2"
        if (Test-Path $candidate) { $env:JAVA_HOME = $candidate }
    }
    if (-not $env:JAVA_HOME) { throw "请先设置 JAVA_HOME 为 JDK 17 路径" }
    if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
    $env:GRADLE_USER_HOME = Join-Path $root ".gradle"
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

    # 中文路径 + 临时目录在 Gradle/AGP 下容易踩坑，映射成纯英文盘符（文件仍全在项目目录内）
    if (-not (Test-Path "Z:\settings.gradle")) {
        if (Test-Path "Z:\") { throw "Z: 已被其它目录占用，请改脚本里的映射盘符" }
        subst Z: "$root"
    }
    New-Item -ItemType Directory -Force -Path "Z:\.tmp", "Z:\.home" | Out-Null
    $env:TEMP = "Z:\.tmp"
    $env:TMP = "Z:\.tmp"
    Set-Location "Z:\"

    $task = if ($Release) { ":app:assembleRelease" } else { ":app:assembleDebug" }
    Write-Host "编译 $task …" -ForegroundColor Cyan
    & (Join-Path $root "gradlew.bat") $task --console=plain --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "编译失败" }
    Set-Location $root
}

$apk = if ($Release) {
    Join-Path $root "app\build\outputs\apk\release\app-release.apk"
} else {
    Join-Path $root "app\build\outputs\apk\debug\app-debug.apk"
}
if (-not (Test-Path $apk)) { throw "找不到 apk: $apk" }

# debug 与 release 共用 .tools/signing/zt-campus-release.jks 签名，
# 所以 -r 覆盖安装永远成立，不需要卸载，也不会丢 shared_prefs。
Write-Host ("覆盖安装 " + (Split-Path -Leaf $apk) + " …") -ForegroundColor Cyan
& $adb -s $Serial install -r -d $apk
if ($LASTEXITCODE -ne 0) { throw "安装失败（若提示签名不一致，说明设备上装的是更早的旧 debug 包，卸载一次即可，之后不会再出现）" }

$info = & $adb -s $Serial shell "dumpsys package cn.ztu.campus" | Select-String -Pattern "versionCode=|versionName="
$info | ForEach-Object { Write-Host $_.Line.Trim() -ForegroundColor Green }
Write-Host "完成。启动：adb -s $Serial shell am start -n cn.ztu.campus/.MainActivity --ei open_tab 1" -ForegroundColor Green
