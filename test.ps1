# Compiles the mod sources together with the test sources and runs ModTests.
# Exits non-zero if compilation or any test check fails.
#
# Adjust the two paths below if your JDK / Starsector install differ.
$ErrorActionPreference = "Stop"

$jdk        = "C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot"
$starsector = "C:\Program Files (x86)\Fractal Softworks\Starsector"

$root    = $PSScriptRoot
$srcDir  = Join-Path $root "src"
$testDir = Join-Path $root "test"
$outDir  = Join-Path $root "build\test-classes"

$javac = Join-Path $jdk "bin\javac.exe"
$java  = Join-Path $jdk "bin\java.exe"

foreach ($p in @($javac, $java)) {
	if (-not (Test-Path $p)) { throw "Not found: $p - check the `$jdk path." }
}
$coreDir = Join-Path $starsector "starsector-core"
if (-not (Test-Path $coreDir)) { throw "Not found: $coreDir - check the `$starsector path." }

# Classpath: every jar in starsector-core (the API plus its dependencies).
$cp = (Get-ChildItem $coreDir -Filter *.jar | ForEach-Object { $_.FullName }) -join ';'

if (Test-Path $outDir) { Remove-Item -Recurse -Force $outDir }
New-Item -ItemType Directory -Force $outDir | Out-Null

$sources = @()
$sources += Get-ChildItem $srcDir  -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$sources += Get-ChildItem $testDir -Recurse -Filter *.java | ForEach-Object { $_.FullName }

Write-Host "Compiling $($sources.Count) source file(s) (mod + tests)..."
& $javac --release 17 -cp $cp -d $outDir $sources
if ($LASTEXITCODE -ne 0) { throw "compile failed (exit $LASTEXITCODE)" }

Write-Host "Running tests..."
Write-Host ""
& $java -cp "$outDir;$cp" uncappedrecovery.ModTests
if ($LASTEXITCODE -ne 0) { throw "TESTS FAILED (exit $LASTEXITCODE)" }

Write-Host ""
Write-Host "All tests passed."
