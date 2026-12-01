param()
# 发布构建：编译 -> 生成并签名发布清单 -> 重新打包 -> 复核 -> 输出到 artifacts
#
# 为什么需要脚本（2026-11-30 踩过的坑）：
#   清单里记录"本版 APK 的 dex 指纹"，而清单本身会进 APK。
#   手工顺序一旦搞错（先写清单再改代码），指纹就与最终 dex 不符，
#   所有正常用户都会看到"dex 被修改过"。顺序固化在脚本里并强制复核。
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File .\release.ps1

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

$env:JAVA_HOME = Join-Path $root ".tools\jdk17\jdk-17.0.21.1+2"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:GRADLE_USER_HOME = Join-Path $root ".gradle"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

$asciiRoot = "D:\ztc"
if (-not (Test-Path (Join-Path $asciiRoot "settings.gradle"))) {
    cmd /c mklink /J $asciiRoot "$root" | Out-Null
}
$tmpDir = Join-Path $asciiRoot ".tmp"
New-Item -ItemType Directory -Force -Path $tmpDir | Out-Null
$env:TEMP = $tmpDir
$env:TMP = $tmpDir

$gradlew = Join-Path $root "gradlew.bat"
$buildTools = Join-Path $env:ANDROID_HOME "build-tools\36.0.0"
$assets = Join-Path $root "app\src\main\assets"
$releaseApk = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
$debugApk = Join-Path $root "app\build\outputs\apk\debug\app-debug.apk"

function Invoke-Build {
    Push-Location $asciiRoot
    # 注意：Gradle/javac 会把编译警告写到 stderr。脚本顶层是 ErrorActionPreference=Stop，
    # 若不临时放宽，这些 stderr 会被当成终止性错误，在判断 $LASTEXITCODE 之前就抛出
    # （1.9.11 实际踩过：构建其实成功了，脚本却因 NativeCommandError 中断）。
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    & $gradlew :app:assembleRelease :app:assembleDebug --console=plain --no-daemon 2>&1 | Out-Null
    $code = $LASTEXITCODE
    $ErrorActionPreference = $prev
    Pop-Location
    if ($code -ne 0) { throw "构建失败 exit=$code" }
}

Write-Host "[1/5] 清理旧清单"
Remove-Item (Join-Path $assets "release-manifest.txt") -Force -ErrorAction SilentlyContinue
Remove-Item (Join-Path $assets "release-manifest.sig") -Force -ErrorAction SilentlyContinue

Write-Host "[2/5] 构建（不含清单）"
Invoke-Build

$badging = & (Join-Path $buildTools "aapt2.exe") dump badging $releaseApk 2>&1 | Select-String "package: name"
$versionCode = "?"
$versionName = "?"
if ($badging -match "versionCode='(\d+)'") { $versionCode = $Matches[1] }
if ($badging -match "versionName='([^']*)'") { $versionName = $Matches[1] }
Write-Host "      APK 版本 $versionCode / $versionName"

Write-Host "[3/5] 生成并签名发布清单"
Push-Location $root
& python "tools\security\gen-manifest.py" --apk $releaseApk --version-code $versionCode --version-name $versionName --patch
$genCode = $LASTEXITCODE
Pop-Location
if ($genCode -ne 0) { throw "清单生成失败" }

Write-Host "[4/5] 重新构建（清单进包）"
Invoke-Build

Write-Host "[5/5] 复核 dex 指纹"
Push-Location $root
$check = & python "tools\security\gen-manifest.py" --apk $releaseApk 2>&1 | Out-String
Pop-Location
$dexHash = ""
$manHash = ""
if ($check -match "dex\s+:\s+([0-9a-f]{64})") { $dexHash = $Matches[1] }
if ($check -match "sha256-0=([0-9a-f]{64})") { $manHash = $Matches[1] }
Write-Host "      dex  $dexHash"
Write-Host "      清单 $manHash"
if ($dexHash -eq "" -or $manHash -eq "") { throw "无法解析指纹" }
if ($dexHash -ne $manHash) { throw "复核失败：dex 与清单不一致，再跑一次本脚本" }

& (Join-Path $buildTools "apksigner.bat") verify $releaseApk *> $null
if ($LASTEXITCODE -ne 0) { throw "签名校验失败" }

$outApk = Join-Path $root "artifacts\ZTCampus-$versionName.apk"
$outDebug = Join-Path $root "artifacts\ZTCampus-$versionName-debug.apk"
Copy-Item $releaseApk $outApk -Force
Copy-Item $debugApk $outDebug -Force

Write-Host ""
Write-Host "完成"
Write-Host "  $outApk"
Write-Host "  $outDebug"
Write-Host "  dex $dexHash（已写入并签名清单）"
