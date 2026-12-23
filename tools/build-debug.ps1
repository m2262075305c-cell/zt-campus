# 临时调试构建：与 release.ps1 相同的环境，只出 debug 包。
$root = Split-Path -Parent $PSScriptRoot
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
Push-Location $asciiRoot
$sdkProp = Join-Path $asciiRoot "local.properties"
"sdk.dir=$($env:ANDROID_HOME -replace '\\','\\')" | Out-File -FilePath $sdkProp -Encoding ascii
$ErrorActionPreference = 'Continue'
& (Join-Path $root "gradlew.bat") :app:assembleDebug --console=plain --no-daemon 2>&1
"EXIT=$LASTEXITCODE"
Pop-Location
