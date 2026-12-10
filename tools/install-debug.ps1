<#
    装 debug 包到真机，并打印后续必须由用户手动完成的两步。
    用法：powershell -ExecutionPolicy Bypass -File .\tools\install-debug.ps1 [-Serial xxx]
#>
param([string]$Serial = "")

$ErrorActionPreference = "Stop"
$repo = Split-Path -Parent $PSScriptRoot
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$apk = Join-Path $repo "app\build\outputs\apk\debug\app-debug.apk"

if (-not (Test-Path $adb)) { Write-Output "找不到 adb：$adb"; exit 1 }
if (-not (Test-Path $apk)) { Write-Output "没有 debug 包，先构建："; Write-Output "  .\gradlew.bat :app:assembleDebug --console=plain --offline"; exit 1 }

$devices = @(& $adb devices | Select-String -Pattern "\tdevice$" | ForEach-Object { ($_ -split "\t")[0] })
if (-not $Serial) {
    if ($devices.Count -eq 0) { Write-Output "没有已授权设备：插 USB，手机上点「允许 USB 调试」。"; exit 1 }
    if ($devices.Count -gt 1) { Write-Output "多设备，用 -Serial 指定："; $devices | ForEach-Object { Write-Output "  $_" }; exit 1 }
    $Serial = $devices[0]
}
$a = @("-s", $Serial)
Write-Output "设备：$Serial"
Write-Output ("APK：{0}  ({1:N0} 字节, {2})" -f $apk, (Get-Item $apk).Length, (Get-Item $apk).LastWriteTime)

& $adb @a install -r $apk
if ($LASTEXITCODE -ne 0) { Write-Output "安装失败（退出码 $LASTEXITCODE），看上面 adb 的输出。"; exit 2 }

& $adb @a shell rm -f /sdcard/Android/data/cn.ztu.campus/files/electric-read-diag.txt 2>$null | Out-Null
Write-Output ""
Write-Output "安装完成，旧诊断已清空。接下来两步只能由用户在手机上完成："
Write-Output "  1) 设置 -> 无障碍 -> 已下载的服务 -> 打开「昭院通 - 电费余额读取」"
Write-Output "     （覆盖安装会重置这项授权；荣耀 ROM 不接受 adb 强制启用）"
Write-Output "  2) 打开钉钉 -> 进「数智昭院」-> 电费页，停留 3 秒以上"
Write-Output ""
Write-Output "然后回来跑：powershell -ExecutionPolicy Bypass -File .\tools\electric-diag.ps1"
