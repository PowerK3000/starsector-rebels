# Builds jars/Rebels.jar. Run it from the mod's folder inside Starsector's mods folder, or pass -Game with the install path.
# Needs JDK 17 or newer, and Nexerelin, LazyLib, MagicLib and LunaLib in the mods folder.
param([string]$Game = (Join-Path $PSScriptRoot '../..'))
$ErrorActionPreference = 'Stop'
$Game = (Resolve-Path $Game).Path
$core = Join-Path $Game 'starsector-core'
if (-not (Test-Path (Join-Path $core 'starfarer.api.jar'))) { throw "Starsector not found in $Game. Pass -Game with its install folder." }
$libs = Get-ChildItem (Join-Path $Game 'mods') -Filter *.jar -Recurse | Where-Object { $_.FullName -match '\\(Nexerelin|LazyLib|MagicLib|LunaLib)[^\\]*\\jars\\' }
if (-not $libs) { throw 'Nexerelin, LazyLib, MagicLib and LunaLib were not found in the mods folder.' }
$classes = New-Item -ItemType Directory (Join-Path $env:TEMP ('rebels-' + [guid]::NewGuid()))
try {
    & javac -encoding UTF-8 -proc:none --release 17 -cp ("$core/*;" + ($libs.FullName -join ';')) -d $classes.FullName (Get-ChildItem (Join-Path $PSScriptRoot 'src') -Recurse -Filter *.java).FullName
    if ($LASTEXITCODE) { throw 'Compile failed' }
    New-Item -ItemType Directory (Join-Path $PSScriptRoot 'jars') -Force | Out-Null
    & jar cf (Join-Path $PSScriptRoot 'jars/Rebels.jar') -C $classes.FullName .
    if ($LASTEXITCODE) { throw 'Packaging failed' }
    'Built jars/Rebels.jar'
} finally { Remove-Item $classes.FullName -Recurse -Force }
