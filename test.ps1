# Runs the self-contained mod test harness (test/uncappedrecovery/ModTests.java).
# Compiles the test sources against the production classes plus the same
# Starsector + Nexerelin jars build.ps1 uses, then runs ModTests as a plain
# Java main. Exits non-zero on any failed assertion so CI / pre-commit hooks
# can gate on it.
#
# Prereqs: build.ps1 has been run at least once so build\classes\ exists.
# Adjust $jdk / $starsector if your install differs (matches build.ps1).
$ErrorActionPreference = "Stop"

$jdk        = "C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot"
$starsector = "C:\Program Files (x86)\Fractal Softworks\Starsector"

$root      = $PSScriptRoot
$testDir   = Join-Path $root "test"
$buildD    = Join-Path $root "build\classes"
$testOutD  = Join-Path $root "build\test-classes"

$javac = Join-Path $jdk "bin\javac.exe"
$java  = Join-Path $jdk "bin\java.exe"
foreach ($p in @($javac, $java)) {
	if (-not (Test-Path $p)) { throw "Not found: $p - check the `$jdk path." }
}
$coreDir = Join-Path $starsector "starsector-core"
if (-not (Test-Path $coreDir)) { throw "Not found: $coreDir - check the `$starsector path." }

# Classpath: starsector-core jars + Nex's jar (for UncappedNexMarketCMD).
# Nex is downloaded into a gitignored cache on first build - see scripts\nex-jar.ps1.
$coreCp = (Get-ChildItem $coreDir -Filter *.jar | ForEach-Object { $_.FullName }) -join ';'
. "$root\scripts\nex-jar.ps1"
$nexJar = Get-NexJarPath -RepoRoot $root

# Production classes must exist - compile them first if they don't, so test.ps1
# can be run standalone.
if (-not (Test-Path $buildD)) {
	Write-Host "build\classes is empty - running build.ps1 first..."
	& (Join-Path $root "build.ps1")
}

# Fresh test compile output.
if (Test-Path $testOutD) { Remove-Item -Recurse -Force $testOutD }
New-Item -ItemType Directory -Force $testOutD | Out-Null

# Compile classpath: starsector core + Nex + already-built production classes.
$compileCp = $coreCp + ';' + $nexJar + ';' + $buildD

$testSources = Get-ChildItem $testDir -Recurse -Filter *.java | ForEach-Object { $_.FullName }
Write-Host "Compiling $($testSources.Count) test source file(s)..."
& $javac --release 17 -cp $compileCp -d $testOutD $testSources
if ($LASTEXITCODE -ne 0) { throw "test javac failed (exit $LASTEXITCODE)" }

# Run classpath: production + test classes + library jars.
$runCp = $testOutD + ';' + $buildD + ';' + $coreCp + ';' + $nexJar

Write-Host ""
Write-Host "Running uncappedrecovery.ModTests..."
Write-Host ""
& $java -cp $runCp uncappedrecovery.ModTests
$testExit = $LASTEXITCODE
if ($testExit -ne 0) { throw "tests failed (exit $testExit)" }
Write-Host ""
Write-Host "All tests passed."
