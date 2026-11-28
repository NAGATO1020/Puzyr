# Kullanım: .\scripts\release.ps1 0.2.0 "Bu sürümde neler var"
# Sürümü yükseltir, imzalı APK derler, commit + etiket atar, GitHub Release yayınlar.
# Telefondaki uygulama açılışta bunu görür ve "Güncelleme var" der.
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [string]$Notes = ""
)
$ErrorActionPreference = "Continue"  # git uyarıları (LF/CRLF) stderr'e yazar; hataları $LASTEXITCODE ile yakalıyoruz
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME", "User") }
if (-not (Test-Path "$root\..\Puzyr-keys\keystore.properties")) { throw "İmza anahtarı bulunamadı: ..\Puzyr-keys" }

$props = Get-Content gradle.properties
$code = [int](($props | Where-Object { $_ -like "puzyrVersionCode=*" }) -replace "puzyrVersionCode=", "") + 1
$props = $props -replace "^puzyrVersionName=.*", "puzyrVersionName=$Version" -replace "^puzyrVersionCode=.*", "puzyrVersionCode=$code"
[IO.File]::WriteAllLines("$root\gradle.properties", $props)

.\gradlew.bat assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw "Derleme başarısız" }

New-Item -ItemType Directory -Force release-out | Out-Null
Copy-Item app\build\outputs\apk\release\app-release.apk release-out\puzyr.apk -Force

git add -A
git commit -m "Sürüm $Version" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
git tag "v$Version"
git push origin main --tags
if (-not $Notes) { $Notes = "Puzyr $Version" }
gh release create "v$Version" release-out\puzyr.apk --title "Puzyr $Version" --notes $Notes
Write-Host "Yayınlandı: v$Version (versionCode $code)"
