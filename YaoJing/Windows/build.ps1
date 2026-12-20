$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force build | Out-Null
& "$env:windir\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:winexe /platform:x64 /codepage:65001 /optimize+ /out:build\YaoJing.exe /r:System.Security.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll Host.cs Desktop.cs Video.cs PrivacyScreen.cs
if ($LASTEXITCODE) { throw 'Windows build failed' }
