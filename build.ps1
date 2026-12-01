# 使用本机工作区内的缓存，避免写入系统临时目录。
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

if (-not $env:JAVA_HOME) {
    $candidate = Join-Path $root ".tools\jdk17\jdk-17.0.21.1+2"
    if (Test-Path $candidate) { $env:JAVA_HOME = $candidate }
}
if (-not $env:JAVA_HOME) { throw "请先设置 JAVA_HOME 为 JDK 17 路径" }
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
$env:GRADLE_USER_HOME = Join-Path $root ".gradle"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

# AGP 与 Gradle 在中文路径下容易触发 Windows 路径/临时目录问题。
# 映射到纯英文盘符，实际文件仍全部位于项目目录。
if (-not (Test-Path "Z:\settings.gradle")) {
    if (Test-Path "Z:\") { throw "Z: 已被其他目录占用，请修改脚本中的映射盘符" }
    subst Z: "$root"
}
New-Item -ItemType Directory -Force -Path "Z:\.tmp", "Z:\.home" | Out-Null
$env:TEMP = "Z:\.tmp"
$env:TMP = "Z:\.tmp"
Set-Location "Z:\"

& (Join-Path $root "gradlew.bat") :app:assembleDebug --no-daemon
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host "`nAPK: $root\app\build\outputs\apk\debug\app-debug.apk" -ForegroundColor Green
