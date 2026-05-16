# Builds the Uncapped Recovery mod jar: compiles src/ against the Starsector
# API and packages the result into jars/UncappedRecovery.jar.
#
# Adjust the two paths below if your JDK / Starsector install differ.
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
