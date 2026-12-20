# Run locally with the paired Android phone attached via USB debugging.
# Applies only to one public Wi-Fi IPv6 address on a shared /64. No persistent routes.
param([string]$Phone, [string]$InterfaceAlias='WLAN', [switch]$Remove, [switch]$Check)
$ErrorActionPreference='Stop'
$nic=Get-NetIPInterface -AddressFamily IPv6 -InterfaceAlias $InterfaceAlias -ConnectionState Connected
if (@($nic).Count -ne 1) { throw 'Select one connected Wi-Fi interface.' }
$idx=$nic.InterfaceIndex
$gateway=(Get-NetRoute -InterfaceIndex $idx -DestinationPrefix '::/0' | Sort-Object RouteMetric | Select-Object -First 1).NextHop
if (!$gateway -or !([ipaddress]$gateway).IsIPv6LinkLocal) { throw 'No IPv6 Wi-Fi gateway.' }
$pc=(Get-NetIPAddress -InterfaceIndex $idx -AddressFamily IPv6 -AddressState Preferred |
    Where-Object { $_.PrefixLength -eq 64 -and $_.IPAddress -match '^[23]' } | Select-Object -First 1).IPAddress
if (!$pc) {throw 'No global IPv6 /64.'}
if (!$Phone) {
    $adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
    $path=& $adb shell ip -6 route get $pc
    if ($LASTEXITCODE -ne 0 -or $path -notmatch '\bdev wlan0\b.*\bsrc ([a-fA-F0-9:]+)') {throw 'Specify the phone Wi-Fi IPv6 with -Phone.'}
    $Phone=$Matches[1]
}
$addr=[ipaddress]$Phone
function Get-Prefix64([ipaddress]$IP){ [BitConverter]::ToString($IP.GetAddressBytes(),0,8) }
if ($addr.AddressFamily -ne 'InterNetworkV6' -or (Get-Prefix64 $addr) -ne (Get-Prefix64 $pc) -or $addr -eq [ipaddress]$pc) {throw 'Not a peer on this Wi-Fi /64.'}
$prefix=$addr.ToString()+'/128'
$existing=Get-NetRoute -InterfaceIndex $idx -DestinationPrefix $prefix -PolicyStore ActiveStore -ErrorAction SilentlyContinue
if($existing -and ($existing.NextHop -ne $gateway -or $existing.RouteMetric -ne 5)) { throw 'An unrelated route already exists. No changes made.' }
if($Check){ [pscustomobject]@{Interface=$InterfaceAlias;Destination=$prefix;Gateway=$gateway;Active=[bool]$existing};return }
if([bool]$existing -eq (!$Remove)){return}
if(!([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole('Administrators')){
    throw 'Run in an administrator PowerShell window.'
}
if ($Remove) {
    Remove-NetRoute -DestinationPrefix $prefix -InterfaceIndex $idx -NextHop $gateway -PolicyStore ActiveStore -Confirm:$false
} else {
    New-NetRoute -DestinationPrefix $prefix -InterfaceIndex $idx -NextHop $gateway -RouteMetric 5 -PolicyStore ActiveStore
}
