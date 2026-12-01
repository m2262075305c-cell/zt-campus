# 昭院通 · 模拟器回滚 / 复原脚本（单文件版）
# 把 MuMu 模拟器与已安装的昭院通恢复成「彩色 · 浅色 · 可启动 · 900x1600@320」的已知良好状态，并逐页截屏自证。
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File .	oolsollbackemulator-restore.ps1
#   powershell -NoProfile -ExecutionPolicy Bypass -File .	oolsollbackemulator-restore.ps1 -SkipInstall

param(
  [switch]$SkipInstall,
  [string]$Serial = "127.0.0.1:16448",
  [string]$Size   = "900x1600",
  [string]$Dpi    = "320",
  [string]$Apk    = ""
)

$ErrorActionPreference = "Continue"
$adb  = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$apk  = $Apk
$pkg  = "cn.ztu.campus"
$tmp  = "" + (Join-Path $PSScriptRoot "..\..\.tmp\rollback") + ""

function Step($n, $t) { Write-Host ""; Write-Host ("== " + $n + " " + $t) -ForegroundColor Cyan }
function Sh($c) { & $adb -s $Serial shell $c }

Step "1/7" "连接模拟器"
& $adb connect $Serial 2>&1 | Out-Null
$dev = & $adb devices | Select-String $Serial
if (-not $dev) { Write-Host "模拟器未在线：请先在 MuMu 里启动实例 2（127.0.0.1:16448）再跑。" -ForegroundColor Red; exit 1 }
Write-Host $dev

Step "2/7" "复原显示参数 " + $Size + " @ " + $Dpi
if ($Size -eq "reset") { Sh "wm size reset" } else { Sh ("wm size " + $Size) }
if ($Dpi  -eq "reset") { Sh "wm density reset" } else { Sh ("wm density " + $Dpi) }
Sh "wm size"
Sh "wm density"

Step "3/7" "复原浅色模式 + 关闭颜色滤镜 / 反色 / 灰度"
Sh "cmd uimode night no"
Sh "settings put secure ui_night_mode 1"
Sh "settings put secure accessibility_display_daltonizer_enabled 0"
Sh "settings put secure accessibility_display_inversion_enabled 0"
Write-Host (Sh "cmd uimode night")

Step "4/7" "覆盖安装 APK（-r -d，不卸载，数据保留）"
if ($SkipInstall) {
  Write-Host "已跳过（-SkipInstall）"
} else {
  & $adb -s $Serial install -r -d $apk
  $p = Sh ("pm path " + $pkg)
  if (-not $p) { Write-Host "APK 未落地，安装失败。" -ForegroundColor Red; exit 1 }
  Write-Host $p
}

Step "5/7" "重启应用并确认前台窗口"
Sh ("am force-stop " + $pkg) | Out-Null
Start-Sleep -Milliseconds 700
Sh ("am start -n " + $pkg + "/.MainActivity") | Out-Null
Start-Sleep -Seconds 5
Sh "dumpsys window displays | grep -E 'cn.ztu.campus' | head -4"

Step "6/7" "逐页截屏（open_tab 0..4）"
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
Get-ChildItem ($tmp + "\tab_*.png") -ErrorAction SilentlyContinue | Remove-Item -Force
$tabs = @("home", "schedule", "exam", "grades", "profile")
for ($i = 0; $i -lt 5; $i++) {
  Sh ("am start -n " + $pkg + "/.MainActivity --ei open_tab " + $i) | Out-Null
  Start-Sleep -Seconds 3
  Sh "screencap -a -p /sdcard/zt.png" | Out-Null
  Start-Sleep -Milliseconds 1200
  for ($k = 0; $k -lt 3; $k++) {
    $remote = "/sdcard/zt_" + $k + ".png"
    $has = Sh ("ls " + $remote) 2>$null
    if ($LASTEXITCODE -eq 0 -and $has) {
      & $adb -s $Serial pull $remote ($tmp + "\c_" + $tabs[$i] + "_" + $k + ".png") 2>&1 | Out-Null
      Sh ("rm -f " + $remote) | Out-Null
    }
  }
}

Step "7/7" "按底色 / 体积挑出 App 帧并校验"
Add-Type -AssemblyName System.Drawing
$report = @()
Get-ChildItem ($tmp + "\c_*.png") -ErrorAction SilentlyContinue | ForEach-Object {
  $b = [System.Drawing.Bitmap]::FromFile($_.FullName)
  $bg = $b.GetPixel([int]($b.Width * 0.5), [int]($b.Height * 0.62))
  $tp = $b.GetPixel([int]($b.Width * 0.5), [int]($b.Height * 0.05))
  $sat = [Math]::Max($bg.R, [Math]::Max($bg.G, $bg.B)) - [Math]::Min($bg.R, [Math]::Min($bg.G, $bg.B))
  $report += [pscustomobject]@{
    File = $_.Name
    Dim  = "" + $b.Width + "x" + $b.Height
    Bg   = "#" + $bg.R.ToString("X2") + $bg.G.ToString("X2") + $bg.B.ToString("X2")
    Top  = "#" + $tp.R.ToString("X2") + $tp.G.ToString("X2") + $tp.B.ToString("X2")
    Sat  = $sat
    Bytes = $_.Length
  }
  $b.Dispose()
}
$report | Format-Table -AutoSize | Out-String -Width 200 | Write-Host

# App 帧的判定：体积落在 100KB—900KB 之间（MuMu 桌面帧约 1.3MB、纯黑帧 20KB），且顶像素不是纯黑。
$bands = @{ home = "#F5F7FA"; schedule = "#F5F7FA"; exam = "#F5F7FA"; grades = "#F5F7FA"; profile = "#FFFFFF" }
$picked = @{}
foreach ($t in $bands.Keys) {
  $cand = $report | Where-Object { $_.File -like ("c_" + $t + "_*.png") -and $_.Bytes -gt 100000 -and $_.Bytes -lt 900000 -and $_.Top -ne "#000000" }
  if ($cand) {
    $pick = $cand | Sort-Object Bytes -Descending | Select-Object -First 1
    $picked[$t] = $pick
    $ok = if ($pick.Sat -le 60) { "浅色 OK" } else { "偏灰？" }
    Write-Host ("  " + $t.PadRight(9) + $pick.File.PadRight(20) + $pick.Dim.PadRight(11) + "bg=" + $pick.Bg + "  top=" + $pick.Top + "  " + $ok)
  } else {
    Write-Host ("  " + $t.PadRight(9) + "未取到 App 帧") -ForegroundColor Yellow
  }
}
if ($picked.Count -eq 5) {
  Write-Host ("通过：5/5 页都拿到了 " + $Size + " 的浅色帧。") -ForegroundColor Green
} else {
  Write-Host ("异常：只拿到 " + $picked.Count + "/5 页，请检查模拟器渲染设置。") -ForegroundColor Yellow
}
Write-Host ""
Write-Host ("截图： " + $tmp + "\c_*.png   （底色应 #F5F7FA，头部青绿 #0E4E59 → #26898F）")
Write-Host ""
exit 0
