param(
    [Parameter(Mandatory = $true)][string]$Version,
    [Parameter(Mandatory = $true)][string]$Notes
)
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Users\Aa082\scoop\apps\temurin17-jdk\current'
$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;C:\WINDOWS\system32;C:\WINDOWS"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

& .\gradlew.bat :app:assembleRelease "-PappVersion=$Version"
if ($LASTEXITCODE -ne 0) { throw "assembleRelease failed" }

$src = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
if (-not (Test-Path $src)) { throw "Signed release APK not found (is signing configured in ~/.gradle/gradle.properties?): $src" }
New-Item -ItemType Directory -Force (Join-Path $root 'dist') | Out-Null
$dst = Join-Path $root "dist\anime-seven-$Version.apk"
Copy-Item $src $dst -Force
Write-Host "APK: $dst"
Write-Host ""
Write-Host "Publish with (not run):"
Write-Host "gh release create v$Version dist/anime-seven-$Version.apk --repo panuwat-oat/anime-seven-app --title `"v$Version`" --notes `"$Notes`""
