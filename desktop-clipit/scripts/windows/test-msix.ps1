<#
  Installs a package from build-msix.ps1 and checks that Clipward works as a Store app.
  For a throwaway machine (CI): it trusts a test certificate and turns on WebView2 debugging.
  Needs Node 22+, and Python with "websockets" and "cryptography".

    scripts/windows/test-msix.ps1 -Msix dist/Clipward_1.0.4_13_x64_TEST.msix -Out dist/test
#>
param([Parameter(Mandatory)] [string] $Msix, [Parameter(Mandatory)] [string] $Out)
$ErrorActionPreference = "Stop"
$repo = Resolve-Path "$PSScriptRoot/../../.."
New-Item $Out -ItemType Directory -Force | Out-Null
$Out = Resolve-Path $Out
$env:PYTHONUTF8 = "1"
$failed = @()

function Check([string] $what, [scriptblock] $test, [int] $seconds = 20) {
  $end = (Get-Date).AddSeconds($seconds); $why = "not true"
  do {
    try { if (& $test) { Write-Host "PASS  $what"; return } } catch { $why = "$_" }
    Start-Sleep -Milliseconds 500
  } while ((Get-Date) -lt $end)
  Write-Host "::error::FAIL  $what ($why)"
  $script:failed += $what
}
function Panel([string] $js) {
  $r = node "$PSScriptRoot/panel.mjs" eval $js 2>&1
  if ($LASTEXITCODE) { throw "$r" }
  $r | ConvertFrom-Json
}
function Desktop-Picture([string] $file) {
  Add-Type -AssemblyName System.Windows.Forms, System.Drawing
  $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
  $bmp = [System.Drawing.Bitmap]::new($b.Width, $b.Height)
  [System.Drawing.Graphics]::FromImage($bmp).CopyFromScreen($b.Location, [System.Drawing.Point]::Empty, $b.Size)
  $bmp.Save($file)
}
function Clipward-Processes { @(Get-Process Clipward -ErrorAction SilentlyContinue) }

# Sign a copy with a throwaway certificate: Windows doesn't install unsigned packages.
$signed = "$Out/signed.msix"
Copy-Item $Msix $signed -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path $Msix))
$reader = [System.IO.StreamReader]::new($zip.GetEntry("AppxManifest.xml").Open())
$manifest = [xml]$reader.ReadToEnd(); $reader.Dispose(); $zip.Dispose()
$cert = New-SelfSignedCertificate -Type Custom -Subject $manifest.Package.Identity.Publisher -KeyUsage DigitalSignature `
  -FriendlyName "Clipward test" -CertStoreLocation Cert:\CurrentUser\My `
  -TextExtension @("2.5.29.37={text}1.3.6.1.5.5.7.3.3", "2.5.29.19={text}")
Export-Certificate -Cert $cert -FilePath "$Out/test.cer" | Out-Null
Import-Certificate -FilePath "$Out/test.cer" -CertStoreLocation Cert:\LocalMachine\TrustedPeople | Out-Null
$signtool = Get-ChildItem "${env:ProgramFiles(x86)}/Windows Kits/10/bin/10.*/x64/signtool.exe" | Select-Object -Last 1
& $signtool sign /fd SHA256 /sha1 $cert.Thumbprint $signed
if ($LASTEXITCODE) { throw "signtool failed" }

$policy = "HKLM:\SOFTWARE\Policies\Microsoft\Edge\WebView2\AdditionalBrowserArguments"
New-Item $policy -Force | Out-Null
Set-ItemProperty $policy -Name "Clipward.exe" -Value "--remote-debugging-port=9222"

Add-AppxPackage $signed
$pkg = Get-AppxPackage $manifest.Package.Identity.Name
if (-not $pkg) { throw "the package did not install" }
Write-Host "Installed $($pkg.PackageFullName)"
$app = "shell:AppsFolder\$($pkg.PackageFamilyName)!Clipward"

Start-Process explorer.exe $app
Check "starts" { (Clipward-Processes).Count -eq 1 }
Check "listens for other devices on port 47823" { Get-NetTCPConnection -LocalPort 47823 -State Listen -ErrorAction SilentlyContinue }
Check "shows its panel (WebView2 works)" { (Panel "document.title + !!window.__TAURI__") -like "*true" } 60
Check "announces itself on the network (mDNS)" { Get-NetUDPEndpoint -LocalPort 5353 -OwningProcess (Clipward-Processes)[0].Id -ErrorAction SilentlyContinue }
Desktop-Picture "$Out/desktop.png"

Check "firewall allows it on private networks" {
  $rules = @(Get-NetFirewallRule | Where-Object { $_.DisplayName -like "*Clipward*" -or $_.Name -like "*$($pkg.PackageFamilyName)*" -or $_.Group -like "*$($pkg.Name)*" })
  $rules | Format-List DisplayName, Group, Enabled, Profile, Direction, Action | Out-String | Write-Host
  $rules.Count -ge 2
}

# Its data belongs to the package, and the private key is in Credential Manager, not in the file.
Check "saves its settings in the package's folder" {
  $script:json = Get-ChildItem "$env:LOCALAPPDATA\Packages\$($pkg.PackageFamilyName)" -Recurse -Filter clipit.json -ErrorAction SilentlyContinue | Select-Object -First 1
  [bool]$script:json
}
Check "keeps the private key in Credential Manager" { $json -and -not (Get-Content $json.FullName -Raw | ConvertFrom-Json).secret } 3

Start-Process explorer.exe $app
Start-Sleep 5
Check "opening it again doesn't start a second copy" { (Clipward-Processes).Count -eq 1 } 3

Check "offers Open at login, off at first" { (Panel "window.__TAURI__.core.invoke('get_open_at_login')") -eq $false } 5
Check "Open at login turns on" { (Panel "window.__TAURI__.core.invoke('set_open_at_login', { enabled: true })") -eq $true } 5
Check "Open at login stays on" { (Panel "window.__TAURI__.core.invoke('get_open_at_login')") -eq $true } 5
Check "Open at login turns off" { (Panel "window.__TAURI__.core.invoke('set_open_at_login', { enabled: false })") -eq $true -and (Panel "window.__TAURI__.core.invoke('get_open_at_login')") -eq $false } 5

# Pair with a pretend iPhone, then send a clip each way.
$follow = "$Out/follow.txt"; Set-Content $follow ""
$demo = "$repo/website/scripts/screenshots/demo_peer.py"
$peer = Start-Process python -PassThru -NoNewWindow -RedirectStandardOutput "$Out/peer.log" -RedirectStandardError "$Out/peer-err.log" -ArgumentList @(
  "`"$demo`"", "127.0.0.1", "--name", "iPhone", "--platform", "ios", "--identity", "`"$Out/peer.json`"",
  "--clip", "`"Meet at Level 3, room Orchid. Bring the HDMI adapter.`"", "--clip", "INV-2026-0412", "--gap", "1", "--hold", "60")
Check "shows the pairing code" { (Panel "document.querySelector('[data-accept]') ? document.querySelector('.code').textContent.length : 0") -ge 6 }
node "$PSScriptRoot/panel.mjs" shot "$Out/pair.png"
Check "pairs when Pair is clicked" { (Panel "(document.querySelector('[data-accept]')?.click(), window.__TAURI__.core.invoke('get_state').then(s => s.trusted.length))") -eq 1 }
Check "puts a received clip on the Windows clipboard" { (Get-Clipboard -Raw) -eq "INV-2026-0412" }
Set-Clipboard "Copied on Windows"
Check "sends what is copied on Windows" { (Panel "window.__TAURI__.core.invoke('get_state').then(s => JSON.stringify(s.history))") -like "*Copied on Windows*" }
foreach ($v in "clips", "devices", "settings") {
  Panel "showView('$v')" | Out-Null
  foreach ($t in "light", "dark") { node "$PSScriptRoot/panel.mjs" shot "$Out/$v-$t.png" $t }
}
Get-Content "$Out/peer.log", "$Out/peer-err.log"
if (-not $peer.HasExited) { Stop-Process $peer }

# Restart: it must remember the paired device.
Clipward-Processes | Stop-Process -Force
Start-Sleep 3
Start-Process explorer.exe $app
Check "remembers paired devices after a restart" { (Panel "window.__TAURI__.core.invoke('get_state').then(s => s.trusted.length)") -eq 1 } 60

Clipward-Processes | Stop-Process -Force
Remove-AppxPackage $pkg.PackageFullName
Check "uninstalls and removes its data" { -not (Test-Path "$env:LOCALAPPDATA\Packages\$($pkg.PackageFamilyName)\LocalCache") }

Remove-Item $signed, "$Out/test.cer", "$Out/peer.json" -Force -ErrorAction SilentlyContinue
if ($failed) { Write-Host "$($failed.Count) check(s) failed: $($failed -join '; ')"; exit 1 }
Write-Host "All checks passed"
