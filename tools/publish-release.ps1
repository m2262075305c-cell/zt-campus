# 昭院通 1.9.50 一键发布：push 代码与 tag → 建 GitHub Release → 上传 APK 附件。
# 运行：powershell -ExecutionPolicy Bypass -File .\tools\publish-release.ps1
#
# 凭据：走本机 Git Credential Manager（你之前 push 过就有缓存），不会打印 token。
# 网络：直连 github.com 不通时，脚本自动尝试本地代理 127.0.0.1:7897（Clash 默认端口）；
#       都不通就请先换个能用的节点再跑。重复运行是安全的：Release 已存在就复用，
#       同名 APK 附件会先删再传。
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$RepoDir  = 'D:\学习项目\zt-campus'
$Repo     = 'm2262075305c-cell/zt-campus'
$Tag      = 'v1.9.50'
$Apk      = "$RepoDir\artifacts\ZTCampus-1.9.50.apk"
$NotesMd  = "$RepoDir\docs\RELEASE-1.9.50.md"
$ApkName  = 'ZTCampus-1.9.50.apk'
$RelName  = '昭院通 1.9.50'

if (-not (Test-Path $Apk))     { throw "找不到 APK：$Apk" }
if (-not (Test-Path $NotesMd)) { throw "找不到发布说明：$NotesMd" }

# ---- 1) 探测网络：直连优先，失败退回本地代理 ----
$proxy = ''
try {
    $null = Invoke-RestMethod -Uri 'https://api.github.com' -Method Head -TimeoutSec 10
    Write-Host 'github.com 直连可用'
} catch {
    try {
        $null = Invoke-RestMethod -Uri 'https://api.github.com' -Method Head -TimeoutSec 10 -Proxy 'http://127.0.0.1:7897'
        $proxy = 'http://127.0.0.1:7897'
        Write-Host "直连不通，改用代理 $proxy"
    } catch {
        throw 'github.com 直连和 127.0.0.1:7897 代理都不可达。请先在 Clash Verge 换一个能用的节点再跑。'
    }
}
$proxyArg = @{}
if ($proxy) { $proxyArg['Proxy'] = $proxy }

# ---- 2) push 代码与 tag ----
$gitProxy = @()
if ($proxy) { $gitProxy = @('-c', "http.proxy=$proxy") }
Write-Host 'push main ...'
& git -C $RepoDir @gitProxy push origin main
if ($LASTEXITCODE -ne 0) { throw 'push main 失败' }
Write-Host "push tag $Tag ..."
& git -C $RepoDir @gitProxy push origin $Tag
if ($LASTEXITCODE -ne 0) { throw "push tag 失败（若 tag 本地不存在，先运行：git -C `"$RepoDir`" tag -a $Tag -m `"$RelName`"）" }

# ---- 3) 从 Git Credential Manager 取 token（不打印） ----
$credOut = "protocol=https`nhost=github.com`n`n" | & git -C $RepoDir credential fill 2>$null
$token = ($credOut | Where-Object { $_ -like 'password=*' }) -replace '^password=', ''
if (-not $token) { throw '没拿到 GitHub 凭据。请先用 git push 成功一次让 Credential Manager 记住账号。' }
$headers = @{
    Authorization          = "Bearer $token"
    Accept                 = 'application/vnd.github+json'
    'X-GitHub-Api-Version' = '2022-11-28'
    'User-Agent'           = 'zt-campus-publish'
}

# ---- 4) 建 Release（已存在则复用） ----
$rel = $null
try {
    $rel = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/tags/$Tag" -Headers $headers @proxyArg
    Write-Host "Release 已存在，复用：$($rel.html_url)"
} catch { }
if (-not $rel) {
    $body = Get-Content $NotesMd -Raw -Encoding UTF8
    $payload = @{ tag_name = $Tag; name = $RelName; body = $body; draft = $false; prerelease = $false } |
        ConvertTo-Json -Compress
    $bytes = [Text.Encoding]::UTF8.GetBytes($payload)
    $rel = Invoke-RestMethod -Method Post -Uri "https://api.github.com/repos/$Repo/releases" `
        -Headers $headers -Body $bytes -ContentType 'application/json; charset=utf-8' @proxyArg
    Write-Host "Release 已创建：$($rel.html_url)"
}

# ---- 5) 上传 APK（同名附件先删再传） ----
$dup = @($rel.assets | Where-Object { $_.name -eq $ApkName })
foreach ($a in $dup) {
    Invoke-RestMethod -Method Delete -Uri $a.url -Headers $headers @proxyArg
    Write-Host '已删除旧的同名附件'
}
$uploadUri = "https://uploads.github.com/repos/$Repo/releases/$($rel.id)/assets?name=$ApkName"
$asset = Invoke-RestMethod -Method Post -Uri $uploadUri -Headers $headers `
    -InFile $Apk -ContentType 'application/vnd.android.package-archive' @proxyArg
$hash = (Get-FileHash $Apk -Algorithm SHA256).Hash
Write-Host "APK 已上传：$($asset.browser_download_url)"
Write-Host "SHA-256：$hash"
Write-Host '发布完成。'
