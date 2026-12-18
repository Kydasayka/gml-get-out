param(
    [string]$Version = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
if (-not $Version) {
    $line = Select-String -Path (Join-Path $root "gradle.properties") -Pattern "^mod_version=(.+)$" | Select-Object -First 1
    if (-not $line) { throw "mod_version not found in gradle.properties" }
    $Version = $line.Matches[0].Groups[1].Value.Trim()
}

Write-Host "Building GML: Get Out! $Version" -ForegroundColor Cyan
Push-Location $root
try {
    & .\gradlew.bat clean build --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed with exit code $LASTEXITCODE" }
} finally {
    Pop-Location
}

$jarName = "gml-get-out-$Version.jar"
$sourcesName = "gml-get-out-$Version-sources.jar"
$jar = Join-Path $root "build\libs\$jarName"
$sources = Join-Path $root "build\libs\$sourcesName"
if (-not (Test-Path $jar)) { throw "Missing $jar" }
if (-not (Test-Path $sources)) { throw "Missing $sources" }

$releaseRoot = Join-Path $root "release"
$bundle = Join-Path $releaseRoot "GML-Get-Out-$Version"
if (Test-Path $bundle) { Remove-Item -Recurse -Force $bundle }
New-Item -ItemType Directory -Force $bundle | Out-Null
New-Item -ItemType Directory -Force (Join-Path $bundle "docs\screenshots") | Out-Null

Copy-Item $jar $bundle
Copy-Item $sources $bundle
Copy-Item (Join-Path $root "LICENSE") $bundle
Copy-Item (Join-Path $root "NOTICE") $bundle
Copy-Item (Join-Path $root "README.md") $bundle
Copy-Item (Join-Path $root "CHANGELOG.md") $bundle
Copy-Item (Join-Path $root "docs\PUBLISHING.md") (Join-Path $bundle "PUBLISHING.md")
Copy-Item (Join-Path $root "docs\PUBLISHING.md") (Join-Path $bundle "docs\PUBLISHING.md")
Copy-Item (Join-Path $root "docs\GUIDE.md") (Join-Path $bundle "GUIDE.md")
Copy-Item (Join-Path $root "docs\GUIDE.md") (Join-Path $bundle "docs\GUIDE.md")
Copy-Item (Join-Path $root "presets") (Join-Path $bundle "presets") -Recurse
Copy-Item (Join-Path $root "docs\screenshots\*") (Join-Path $bundle "docs\screenshots") -Recurse

$notes = Join-Path $root "docs\RELEASE_NOTES_v$Version.md"
if (Test-Path $notes) {
    Copy-Item $notes (Join-Path $bundle "RELEASE_NOTES.md")
    Copy-Item $notes (Join-Path $bundle "docs\RELEASE_NOTES_v$Version.md")
} else {
    "# GML: Get Out! $Version`n" | Set-Content (Join-Path $bundle "RELEASE_NOTES.md") -Encoding UTF8
    "# GML: Get Out! $Version`n" | Set-Content (Join-Path $bundle "docs\RELEASE_NOTES_v$Version.md") -Encoding UTF8
}

$hashLines = @()
foreach ($name in @($jarName, $sourcesName)) {
    $file = Join-Path $bundle $name
    $hash = (Get-FileHash -Path $file -Algorithm SHA256).Hash.ToLowerInvariant()
    $hashLines += "$hash  $name"
}
$hashLines | Set-Content (Join-Path $bundle "SHA256SUMS.txt") -Encoding ASCII

$zip = Join-Path $releaseRoot "GML-Get-Out-$Version.zip"
if (Test-Path $zip) { Remove-Item -Force $zip }
Compress-Archive -Path (Join-Path $bundle "*") -DestinationPath $zip -CompressionLevel Optimal

$allHashes = @()
foreach ($file in @($jar, $sources, $zip)) {
    $name = Split-Path $file -Leaf
    $hash = (Get-FileHash -Path $file -Algorithm SHA256).Hash.ToLowerInvariant()
    $allHashes += "$hash  $name"
}
$allHashes | Set-Content (Join-Path $releaseRoot "SHA256SUMS.txt") -Encoding ASCII

Write-Host ""
Write-Host "Release package ready:" -ForegroundColor Green
Write-Host "  Folder: $bundle"
Write-Host "  Zip:    $zip"
Write-Host "  Hashes: $(Join-Path $releaseRoot 'SHA256SUMS.txt')"
Write-Host ""
Get-ChildItem $bundle | Select-Object Name, Length | Format-Table -AutoSize
