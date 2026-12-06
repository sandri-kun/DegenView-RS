param(
    [string]$UpstreamRoot
)

$ErrorActionPreference = 'Stop'
$androidRoot = Split-Path -Parent $PSScriptRoot
$repoRoot = Split-Path -Parent $androidRoot
if (-not $UpstreamRoot) {
    $UpstreamRoot = $repoRoot
}
$UpstreamRoot = (Resolve-Path -LiteralPath $UpstreamRoot).Path
$vendorRoot = [IO.Path]::GetFullPath((Join-Path $androidRoot 'rust-bridge/upstream'))
$expectedPrefix = [IO.Path]::GetFullPath((Join-Path $androidRoot 'rust-bridge')) + [IO.Path]::DirectorySeparatorChar
if (-not $vendorRoot.StartsWith($expectedPrefix, [StringComparison]::OrdinalIgnoreCase)) {
    throw "Refusing to replace vendor directory outside rust-bridge: $vendorRoot"
}

$sources = @(
    @{ Source = 'src/pine'; Destination = 'pine' },
    @{ Source = 'src/model/chart/kind.rs'; Destination = 'model/chart/kind.rs' },
    @{ Source = 'src/model/chart/synthetic'; Destination = 'model/chart/synthetic' },
    @{ Source = 'src/model/forecast/volume_profile.rs'; Destination = 'model/forecast/volume_profile.rs' }
)
foreach ($entry in $sources) {
    $sourcePath = Join-Path $UpstreamRoot $entry.Source
    if (-not (Test-Path -LiteralPath $sourcePath)) {
        throw "Upstream source not found: $sourcePath"
    }
}

if (Test-Path -LiteralPath $vendorRoot) {
    Remove-Item -LiteralPath $vendorRoot -Recurse -Force
}
foreach ($entry in $sources) {
    $sourcePath = Join-Path $UpstreamRoot $entry.Source
    $destinationPath = Join-Path $vendorRoot $entry.Destination
    $destinationParent = Split-Path -Parent $destinationPath
    New-Item -ItemType Directory -Force -Path $destinationParent | Out-Null
    Copy-Item -LiteralPath $sourcePath -Destination $destinationPath -Recurse -Force
}

# The upstream debugger reserves a 64-bit call-site namespace. Keep the same reservation on
# 64-bit targets and use a disjoint high range on Android's 32-bit ABIs.
$debugExpression = Join-Path $vendorRoot 'pine/debug/expression.rs'
$debugSource = [IO.File]::ReadAllText($debugExpression)
$oldCallSiteBase = 'const CALL_SITE_BASE: usize = 1 << 40;'
if (-not $debugSource.Contains($oldCallSiteBase)) {
    throw 'The upstream debugger call-site constant changed; review its Android 32-bit portability before syncing.'
}
$debugSource = $debugSource.Replace(
    $oldCallSiteBase,
    'const CALL_SITE_BASE: usize = if usize::BITS > 40 { 1usize << 40 } else { 1usize << 28 };'
)
[IO.File]::WriteAllText($debugExpression, $debugSource)

$revision = git -C $UpstreamRoot rev-parse HEAD 2>$null
if ($LASTEXITCODE -ne 0) {
    $revision = 'unknown (source directory is not a Git checkout)'
}
[IO.File]::WriteAllText((Join-Path $vendorRoot 'UPSTREAM_REVISION'), "$revision`n")
Write-Output "Updated vendored Pine sources from $UpstreamRoot at $revision"
