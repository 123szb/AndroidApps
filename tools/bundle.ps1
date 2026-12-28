$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$apps = [ordered]@{
    QingSwipe = '轻滑'
    IPv6Pilot = '青络'
    QingSkip = '轻跃'
    ShiYin = '拾音'
    ShuangTu = '双途'
    LiuYing = '流影'
    YaoJing = '遥境'
    JingYu = '静域'
    DaoJiang = '岛匠'
    DaoJiangGlobal = '岛匠国际版'
}
New-Item -ItemType Directory -Force dist | Out-Null
$assets = [Collections.Generic.List[object]]::new()
$paths = foreach ($app in $apps.GetEnumerator()) {
    $gradle = Get-Content -Raw "$($app.Key)/app/build.gradle"
    if ($gradle -notmatch "versionName\s*=\s*'([0-9.]+)'") { throw "Missing version in $($app.Key)" }
    $apk = Get-Item -LiteralPath "$($app.Key)/$($app.Value)-$($Matches[1]).apk"
    # App updaters select the exact package, version code and version name.
    $pkg = [regex]::Match($gradle, "namespace\s*=\s*'([a-z0-9_.]+)'").Groups[1].Value
    $code = [regex]::Match($gradle, "versionCode\s*=\s*([0-9]+)").Groups[1].Value
    if (!$pkg -or !$code) { throw "Missing package or version code in $($app.Key)" }
    $asset = "$pkg-$code-$($Matches[1]).apk"
    Copy-Item -LiteralPath $apk.FullName -Destination "dist/$asset"
    $assets.Add([ordered]@{
        name = $asset
        size = $apk.Length
        digest = 'sha256:' + (Get-FileHash -LiteralPath $apk.FullName).Hash.ToLowerInvariant()
    })
    $archive = [IO.Compression.ZipFile]::OpenRead($apk.FullName)
    try {
        if (!$archive.GetEntry('AndroidManifest.xml') -or !$archive.GetEntry('classes.dex')) {
            throw "Invalid APK: $apk"
        }
    } finally { $archive.Dispose() }
    $apk
}
@{assets=$assets} | ConvertTo-Json -Depth 4 -Compress |
    Set-Content -Encoding utf8NoBOM dist/updates.json
$dest = Join-Path $PWD 'dist/AndroidApps.zip'
$stream = [IO.File]::Create($dest)
try {
    $zip = [IO.Compression.ZipArchive]::new($stream, [IO.Compression.ZipArchiveMode]::Create)
    try {
        foreach ($file in $paths) {
            $entry = $zip.CreateEntry($file.Name,[IO.Compression.CompressionLevel]::NoCompression)
            $entry.LastWriteTime = [DateTimeOffset]::Parse('2000-01-01T00:00:00Z')
            $output = $entry.Open()
            try { $output.Write([IO.File]::ReadAllBytes($file.FullName)) } finally { $output.Dispose() }
        }
    } finally { $zip.Dispose() }
} finally { $stream.Dispose() }
$paths + (Get-Item $dest) | ForEach-Object {
    "$((Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant())  $($_.Name)"
} | Set-Content -Encoding utf8NoBOM dist/SHA256SUMS.txt
$paths.Name | ForEach-Object { "- $_" } | Set-Content -Encoding utf8NoBOM dist/versions.md
