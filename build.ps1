# Builds the Uncapped Recovery mod jar: compiles src/ against the Starsector
# API and packages the result into jars/UncappedRecovery.jar.
#
# Pass -Package to also produce a forum-ready release zip under dist/.
#
# Adjust the two paths below if your JDK / Starsector install differ.
param([switch]$Package)

$ErrorActionPreference = "Stop"

$jdk        = "C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot"
$starsector = "C:\Program Files (x86)\Fractal Softworks\Starsector"

$root    = $PSScriptRoot
$srcDir  = Join-Path $root "src"
$buildD  = Join-Path $root "build\classes"
$jarsDir = Join-Path $root "jars"
$outJar  = Join-Path $jarsDir "UncappedRecovery.jar"

$javac = Join-Path $jdk "bin\javac.exe"
$jar   = Join-Path $jdk "bin\jar.exe"

foreach ($p in @($javac, $jar)) {
	if (-not (Test-Path $p)) { throw "Not found: $p - check the `$jdk path." }
}
$coreDir = Join-Path $starsector "starsector-core"
if (-not (Test-Path $coreDir)) { throw "Not found: $coreDir - check the `$starsector path." }

# Classpath: every jar in starsector-core (the API plus its dependencies).
$cp = (Get-ChildItem $coreDir -Filter *.jar | ForEach-Object { $_.FullName }) -join ';'

# Nexerelin's jar is required at COMPILE time because UncappedNexMarketCMD
# extends Nex_MarketCMD. At RUNTIME the reference is lazy: the class is only
# resolved if a Nex-compat probe at game load succeeds (UncappedRecoveryModPlugin),
# so end users without Nexerelin never load it - no NoClassDefFoundError.
# Downloaded from GitHub releases into .cache\nex\ on first build, pinned to
# a specific version and SHA-256 verified for reproducibility - see
# scripts\nex-jar.ps1.
. "$root\scripts\nex-jar.ps1"
$nexJar = Get-NexJarPath -RepoRoot $root
$cp += ";" + $nexJar

# Fresh compile output.
if (Test-Path $buildD) { Remove-Item -Recurse -Force $buildD }
New-Item -ItemType Directory -Force $buildD  | Out-Null
New-Item -ItemType Directory -Force $jarsDir | Out-Null

$sources = Get-ChildItem $srcDir -Recurse -Filter *.java | ForEach-Object { $_.FullName }
Write-Host "Compiling $($sources.Count) source file(s)..."
& $javac --release 17 -cp $cp -d $buildD $sources
if ($LASTEXITCODE -ne 0) { throw "javac failed (exit $LASTEXITCODE)" }

& $jar --create --file $outJar -C $buildD .
if ($LASTEXITCODE -ne 0) { throw "jar failed (exit $LASTEXITCODE)" }

Write-Host "Built $outJar"

# --- optional: forum-ready release zip ------------------------------------
# Stages only the files a player needs into dist\uncapped_recovery\ and zips
# them. Source, build output, dev tooling and repo docs are left out. The zip's
# top-level folder is uncapped_recovery\ so it extracts straight into mods\.
if ($Package) {
	# Mod version from mod_info.json (object form: major/minor/patch).
	$info = Get-Content (Join-Path $root "mod_info.json") -Raw | ConvertFrom-Json
	$v = $info.version
	$version = "$($v.major).$($v.minor).$($v.patch)"

	$distDir  = Join-Path $root "dist"
	$stageDir = Join-Path $distDir "uncapped_recovery"
	$zipPath  = Join-Path $distDir "UncappedRecovery-$version.zip"

	if (Test-Path $stageDir) { Remove-Item -Recurse -Force $stageDir }
	if (Test-Path $zipPath)  { Remove-Item -Force $zipPath }
	New-Item -ItemType Directory -Force $stageDir | Out-Null

	# Always-present payload.
	Copy-Item (Join-Path $root "mod_info.json") $stageDir
	Copy-Item (Join-Path $root "LICENSE")       $stageDir
	Copy-Item (Join-Path $root "data") (Join-Path $stageDir "data") -Recurse
	New-Item -ItemType Directory -Force (Join-Path $stageDir "jars") | Out-Null
	Copy-Item $outJar (Join-Path $stageDir "jars")

	# Strip the dev-only debugSelector key from the shipped config - it is only
	# useful for mod development and defaults to false when absent (see Config).
	$cfg = Join-Path $stageDir "data\config\uncapped_recovery.json"
	(Get-Content $cfg) | Where-Object { $_ -notmatch '"debugSelector"' } |
		Set-Content -Path $cfg -Encoding utf8

	# Optional payload, included only once it exists (changelog, Version Checker).
	foreach ($opt in @("changelog.txt", "uncapped_recovery.version")) {
		$p = Join-Path $root $opt
		if (Test-Path $p) { Copy-Item $p $stageDir }
	}

	# Use .NET's ZipFile instead of Compress-Archive - the cmdlet trips on file
	# locks (e.g. AV on-access scanning of the freshly-copied jar) and can
	# silently produce a partial or missing zip. ZipFile.CreateFromDirectory
	# with includeBaseDirectory=$true puts uncapped_recovery\ at the zip root
	# so it extracts straight into mods\.
	Add-Type -AssemblyName System.IO.Compression.FileSystem
	[System.IO.Compression.ZipFile]::CreateFromDirectory(
		$stageDir, $zipPath,
		[System.IO.Compression.CompressionLevel]::Optimal,
		$true)
	Write-Host "Packaged $zipPath"
}
