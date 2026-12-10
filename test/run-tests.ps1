param(
    [switch]$UseFixture
)

$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
$testSource = Join-Path $PSScriptRoot "Phase11IntegrationTest.java"
$localDatabase = Join-Path $projectRoot "database\library.db"
$localDataset = Join-Path $projectRoot "dataset\books.csv"
$fixtureDataset = Join-Path $PSScriptRoot "fixtures\books-ci.csv"
$temporaryDirectory = $null
$testBuildDirectory = $null

if (-not $UseFixture -and
    (Test-Path -LiteralPath $localDatabase -PathType Leaf) -and
    (Test-Path -LiteralPath $localDataset -PathType Leaf)) {
    $databasePath = $localDatabase
    $datasetPath = $localDataset
    $expectedImportedCount = 11127
} else {
    if (-not (Test-Path -LiteralPath $fixtureDataset -PathType Leaf)) {
        throw "Neither the local catalogue nor the CI fixture is available."
    }
    $temporaryDirectory = Join-Path $env:TEMP ("LibraryManagementTests-" + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $temporaryDirectory | Out-Null
    $databasePath = Join-Path $temporaryDirectory "baseline.db"
    [System.IO.File]::WriteAllBytes($databasePath, [byte[]]::new(0))
    $datasetPath = $fixtureDataset
    $expectedImportedCount = 2
}

try {
    & (Join-Path $projectRoot "build.ps1")
    if ($LASTEXITCODE -ne 0) {
        throw "Application build failed."
    }

    $testBuildDirectory = Join-Path $env:TEMP ("LibraryManagementPhase11TestBuild-" + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $testBuildDirectory | Out-Null
    $classpath = "bin;$(Join-Path $projectRoot 'lib\*')"

    & javac -encoding UTF-8 -cp $classpath -d $testBuildDirectory $testSource
    if ($LASTEXITCODE -ne 0) {
        throw "Integration-test compilation failed."
    }

    & java -cp "$testBuildDirectory;$classpath" Phase11IntegrationTest `
        $databasePath $datasetPath $expectedImportedCount
    if ($LASTEXITCODE -ne 0) {
        throw "Phase 11 integration tests failed."
    }
} finally {
    if ($testBuildDirectory -and (Test-Path -LiteralPath $testBuildDirectory -PathType Container)) {
        Remove-Item -LiteralPath $testBuildDirectory -Recurse -Force
    }
    if ($temporaryDirectory -and (Test-Path -LiteralPath $temporaryDirectory -PathType Container)) {
        Remove-Item -LiteralPath $temporaryDirectory -Recurse -Force
    }
}
