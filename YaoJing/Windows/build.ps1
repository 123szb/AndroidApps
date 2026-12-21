param([string]$Output='build\YaoJing.exe')
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force build | Out-Null
$package='build\qrcoder.1.6.0.nupkg'
$dll='build\lib\QRCoder.dll'
New-Item -ItemType Directory -Force build\lib | Out-Null
if (!(Test-Path $package)) {
    Invoke-WebRequest -UseBasicParsing 'https://api.nuget.org/v3-flatcontainer/qrcoder/1.6.0/qrcoder.1.6.0.nupkg' -OutFile $package
}
if ((Get-FileHash $package -Algorithm SHA256).Hash -ne 'D84BFFE9DECF1FA2B8755610407959F998209029C3B6B95A1B282CEB9983A36F') {
    throw 'Invalid QRCoder package digest'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead((Resolve-Path $package))
try { [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry('lib/net40/QRCoder.dll'),(Join-Path $PSScriptRoot $dll),$true) }
finally { $zip.Dispose() }
& "$env:windir\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:winexe /platform:x64 /codepage:65001 /optimize+ "/out:$Output" "/r:$dll" "/resource:$dll,QRCoder.dll" /resource:QRCoder-LICENSE.txt /r:System.Security.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll Host.cs Desktop.cs Video.cs PrivacyScreen.cs
if ($LASTEXITCODE) { throw 'Windows build failed' }
