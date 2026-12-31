<#
  Builds the Microsoft Store package (.msix). Needs the Tauri CLI and the Windows SDK.

    scripts/windows/build-msix.ps1 -Version 1.0.4 -Build 13

  Writes dist/Clipward_<version>_<build>_x64.msix, unsigned: the Store signs it. Until
  windows-store/identity.json has the values from Partner Center, it uses a test identity
  and the file name ends in _TEST: the Store won't accept that one.
#>
param(
  [Parameter(Mandatory)] [string] $Version,
  [Parameter(Mandatory)] [int] $Build,
  [string] $TauriCmd = "tauri"
)
$ErrorActionPreference = "Stop"
$PSNativeCommandUseErrorActionPreference = $true
$root = Resolve-Path "$PSScriptRoot/../.."
$store = "$root/windows-store"
$dist = "$root/dist"
$work = "$dist/msix-work"
$layout = "$work/layout"

# The Store keeps the 4th number for itself (it must be 0) and refuses a version it already has.
# Clipward re-releases a version with a higher build, so the build goes into the 3rd number.
if ($Version -notmatch '^(\d+)\.(\d+)\.(\d+)$') { throw "Version must look like 1.2.3, got '$Version'" }
$major, $minor, $patch = [int]$Matches[1], [int]$Matches[2], [int]$Matches[3]
if ($major -lt 1 -or $patch -gt 64 -or $Build -lt 0 -or $Build -gt 999) { throw "No Store version for $Version build $Build (patch at most 64, build at most 999)" }
$storeVersion = "$major.$minor.$($patch * 1000 + $Build).0"

$id = Get-Content "$store/identity.json" -Raw | ConvertFrom-Json
$suffix = ""
if (-not ($id.name -and $id.publisher -and $id.publisherDisplayName)) {
  Write-Host "::warning::windows-store/identity.json is not filled in: building a test package the Store won't accept"
  $id = [pscustomobject]@{ name = "Clipward.Test"; publisher = "CN=Clipward Test"; publisherDisplayName = "Clipward Test" }
  $suffix = "_TEST"
}

# The newest installed SDK's x64 tools.
$sdk = Get-ChildItem "${env:ProgramFiles(x86)}/Windows Kits/10/bin/10.*/x64/makeappx.exe" |
  Sort-Object { [version]$_.Directory.Parent.Name } | Select-Object -Last 1 -ExpandProperty DirectoryName
if (-not $sdk) { throw "Windows SDK (makeappx.exe) not found" }

if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item $layout -ItemType Directory -Force | Out-Null

# The app itself, without an installer. The name is what Task Manager and the firewall show.
$config = @{ productName = "Clipward"; version = $Version } | ConvertTo-Json -Compress
Set-Content "$work/tauri.json" $config
Push-Location $root
try { & $TauriCmd build --no-bundle --config "$work/tauri.json" } finally { Pop-Location }

$xml = [xml](Get-Content "$store/AppxManifest.xml" -Raw)
$xml.Package.Identity.Name = $id.name
$xml.Package.Identity.Publisher = $id.publisher
$xml.Package.Identity.Version = $storeVersion
$xml.Package.Properties.PublisherDisplayName = $id.publisherDisplayName
$xml.Save("$layout/AppxManifest.xml")
Copy-Item "$store/Assets" "$layout/Assets" -Recurse

# resources.pri maps the logo names in the manifest to the right size. One file for all sizes:
# makepri's default config would split them into separate resource packages.
& "$sdk/makepri.exe" createconfig /cf "$work/pri.xml" /dq en-US /pv 10.0.0 /o
$pri = [xml](Get-Content "$work/pri.xml" -Raw)
$packaging = $pri.resources.SelectSingleNode("packaging")
if ($packaging) { [void]$pri.resources.RemoveChild($packaging) }
$pri.Save("$work/pri.xml")
& "$sdk/makepri.exe" new /pr $layout /cf "$work/pri.xml" /mn "$layout/AppxManifest.xml" /of "$layout/resources.pri" /o

$target = if ($env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR } else { "$root/src-tauri/target" }
Copy-Item "$target/release/clip-it.exe" "$layout/Clipward.exe"

$out = "$dist/Clipward_${Version}_${Build}_x64$suffix.msix"
& "$sdk/makeappx.exe" pack /d $layout /p $out /o
Write-Host "Built $out (Store version $storeVersion)"
if ($env:GITHUB_OUTPUT) { "msix=$out" >> $env:GITHUB_OUTPUT }
