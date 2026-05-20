# Returns the absolute path to a cached ExerelinCore.jar, downloading from
# Nexerelin's GitHub releases and SHA-256 verifying it if not yet cached.
# Pinned to a specific Nexerelin version for reproducible builds - bump
# $nexVersion / $nexSha256 together when targeting a newer Nex.
#
# Both build.ps1 and test.ps1 dot-source this file:
#   . "$PSScriptRoot\scripts\nex-jar.ps1"
#   $nexJar = Get-NexJarPath -RepoRoot $PSScriptRoot
#
# The cache lives under .cache\nex\ (gitignored); deleting it forces a
# fresh download on the next build.

function Get-NexJarPath {
	param(
		[Parameter(Mandatory = $true)][string]$RepoRoot
	)

	# Pinned Nexerelin release. The mod compiles against this version's
	# Nex_MarketCMD API; runtime falls back gracefully if a different Nex
	# version is installed and breaks linkage (see UncappedRecoveryModPlugin's
	# Nex-compat probe). Bump version + hash together to update.
	$nexVersion = "0.12.1e"
	$nexSha256  = "387C1DB41FC5BFD345DAE17D7BF4C946CAAA9DF0743BC8803151A659CF99177A"

	$cacheDir = Join-Path $RepoRoot ".cache\nex"
	$jarPath  = Join-Path $cacheDir "ExerelinCore-$nexVersion.jar"

	if (Test-Path $jarPath) {
		return $jarPath
	}

	New-Item -ItemType Directory -Force $cacheDir | Out-Null
	$tmpZip = Join-Path $cacheDir "Nexerelin_$nexVersion.zip"
	$url = "https://github.com/Histidine91/Nexerelin/releases/download/v$nexVersion/Nexerelin_$nexVersion.zip"

	Write-Host "Downloading Nexerelin $nexVersion from GitHub releases..."
	# ProgressPreference suppresses the slow PowerShell-WriteProgress bar.
	$prev = $ProgressPreference
	$ProgressPreference = 'SilentlyContinue'
	try {
		Invoke-WebRequest -Uri $url -OutFile $tmpZip
	} finally {
		$ProgressPreference = $prev
	}

	# Verify checksum before trusting the bytes - pinned-version build means
	# nothing if the download silently changed.
	$actualSha = (Get-FileHash -Algorithm SHA256 $tmpZip).Hash
	if ($actualSha -ne $nexSha256) {
		Remove-Item $tmpZip
		throw "Nexerelin $nexVersion checksum mismatch. Expected $nexSha256, got $actualSha. Either the release was re-uploaded (check GitHub and update `$nexSha256 in scripts\nex-jar.ps1) or the download was tampered with."
	}

	# Extract only ExerelinCore.jar - skip the ~11 MB of mod assets we do not
	# need for compilation.
	Add-Type -AssemblyName System.IO.Compression.FileSystem
	$zip = [System.IO.Compression.ZipFile]::OpenRead($tmpZip)
	try {
		$entry = $zip.Entries | Where-Object { $_.FullName -like "*ExerelinCore.jar" } | Select-Object -First 1
		if (-not $entry) {
			throw "ExerelinCore.jar not found inside Nexerelin_$nexVersion.zip - the release layout may have changed."
		}
		[System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $jarPath, $true)
	} finally {
		$zip.Dispose()
	}
	Remove-Item $tmpZip

	Write-Host "Cached Nexerelin $nexVersion -> $jarPath"
	return $jarPath
}
