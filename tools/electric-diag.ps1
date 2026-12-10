<#
    电费读屏诊断：拉取 + 判读。
    用法：
        powershell -ExecutionPolicy Bypass -File .\tools\electric-diag.ps1
        ... -Serial A89VUT1621007506      # 多设备时指定
        ... -Clear                        # 先清掉旧诊断，再让用户操作一次
    输出：诊断副本落 <仓库>\.tmp\electric-read-diag.txt，并在屏幕上给出判读结论。
#>
param(
    [string]$Serial = "",
    [switch]$Clear
)

$ErrorActionPreference = "Stop"
$repo = Split-Path -Parent $PSScriptRoot
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$remote = "/sdcard/Android/data/cn.ztu.campus/files/electric-read-diag.txt"
$local = Join-Path $repo ".tmp\electric-read-diag.txt"
$nl = [Environment]::NewLine

if (-not (Test-Path $adb)) { Write-Output "找不到 adb：$adb"; exit 1 }

$devices = @(& $adb devices | Select-String -Pattern "\tdevice$" | ForEach-Object { ($_ -split "\t")[0] })
if (-not $Serial) {
    if ($devices.Count -eq 0) { Write-Output "没有已授权的设备，先插 USB 并在手机上点「允许调试」。"; exit 1 }
    if ($devices.Count -gt 1) { Write-Output "连了多台设备，请用 -Serial 指定："; $devices | ForEach-Object { Write-Output "  $_" }; exit 1 }
    $Serial = $devices[0]
}
$adbArgs = @("-s", $Serial)
Write-Output "设备：$Serial"

if ($Clear) {
    & $adb @adbArgs shell rm -f $remote 2>$null | Out-Null
    Write-Output "已清除旧诊断。现在去钉钉打开电费页停 3 秒，再跑一次本脚本。"
    exit 0
}

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $local) | Out-Null
$raw = & $adb @adbArgs exec-out cat $remote 2>$null
if (-not $raw) {
    # 个别 ROM 不给 shell 读 Android/data，退回以应用身份读（debug 包允许 run-as）
    $raw = & $adb @adbArgs shell run-as cn.ztu.campus cat $remote 2>$null
}
if (-not $raw) {
    Write-Output "诊断文件不存在或为空：$remote"
    Write-Output "排查顺序：1) 装的是 debug 包？ 2) 无障碍里「昭院通 - 电费余额读取」确实开着？ 3) 钉钉里打开过电费页并停留 3 秒？"
    exit 2
}
$lines = @($raw -split '\r?\n' | Where-Object { $_ -ne "" })
[string]::Join($nl, $lines) | Set-Content -Path $local -Encoding UTF8

Write-Output ("=" * 60)
Write-Output ("共 {0} 行，副本：{1}" -f $lines.Count, $local)
Write-Output ("=" * 60)
$lines | Select-Object -First 30 | ForEach-Object { Write-Output $_ }
if ($lines.Count -gt 150) {
    Write-Output ("  ......（中间省略 {0} 行）......" -f ($lines.Count - 150))
}
$lines | Select-Object -Last 120 | ForEach-Object { Write-Output $_ }
Write-Output ("=" * 60)

$text = [string]::Join($nl, $lines)
$config = @($lines | Where-Object { $_ -match '\[CONFIG\]' } | Select-Object -Last 1)
$eventCount = @($lines | Where-Object { $_ -match '\[EVENT\]' }).Count
$outcomes = @($lines | Where-Object { $_ -match '\[OUTCOME\]' })
$balanceHit = [regex]::Match($text, 'balance=([0-9.]+)')

Write-Output "判读："
if (-not ($text -match 'service connected')) {
    Write-Output "  - 没有 service connected：服务从未连上。先确认无障碍开关真为「开」，必要时关掉再开一次。"
} elseif ($config -and -not ($config -match 'retrieveWindows=true')) {
    Write-Output "  - CONFIG 里 retrieveWindows=false：getWindows() 拿不到窗口，装的很可能是旧包，重装今天这版。"
}
if ($eventCount -eq 0) {
    Write-Output "  - 没有 EVENT：钉钉的事件没送到服务。确认钉钉里确实打开过电费页，且包名是 com.alibaba.android.rimet。"
} elseif ($text -match '\[NOROOT\]') {
    Write-Output "  - 出现 NOROOT：窗口与活跃窗口都拿不到根节点，读屏这条路在钉钉上基本到头，转兜底（手动录入 / 内嵌 WebView）。"
} elseif ($text -match 'roots=0') {
    Write-Output "  - roots=0：同上，钉钉不暴露窗口节点。"
} elseif ($text -match '\[EVENT\][^\n]*texts=0') {
    Write-Output "  - 有节点但 texts=0：钉钉的 WebView 没把 DOM 文本交给无障碍。"
} elseif ($text -match 'looksLikePage=false') {
    Write-Output "  - 有文字但判定不通过：看上面 [T] 行实际有哪些词，再放宽 ElectricScreenParser.looksLikeElectricPage。"
} elseif ($balanceHit.Success) {
    Write-Output ("  - 成功读到 balance={0}" -f $balanceHit.Groups[1].Value)
} elseif ($outcomes.Count -gt 0) {
    Write-Output "  - 判定通过但没解析出余额：看 [T] 行里「余额」和数值的实际排布，调 ElectricScreenParser 的布局假设。"
} else {
    Write-Output "  - 文件里没有可识别结论，把整个文件贴回来。"
}
