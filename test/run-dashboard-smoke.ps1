$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
$databasePath = Join-Path $projectRoot "database\library.db"
$temporaryDirectory = Join-Path $env:TEMP "LibraryManagementDashboardSmoke"
$buildDirectory = Join-Path $temporaryDirectory "build"
$screenshots = Join-Path $temporaryDirectory "screenshots"
$databaseCopy = Join-Path $temporaryDirectory "library-smoke.db"

if (-not (Test-Path -LiteralPath $databasePath -PathType Leaf)) {
    throw "Project database not found: $databasePath"
}
if (-not (Get-Command "javac" -ErrorAction SilentlyContinue)) {
    throw "JDK 17 or newer is required to run the dashboard smoke test."
}

& (Join-Path $projectRoot "build.ps1")
if ($LASTEXITCODE -ne 0) {
    throw "Application build failed; dashboard smoke test was not started."
}

New-Item -ItemType Directory -Force -Path $buildDirectory, $screenshots | Out-Null
Copy-Item -LiteralPath $databasePath -Destination $databaseCopy -Force

$classpath = "bin;$(Join-Path $projectRoot 'lib\*')"
$testSource = Join-Path $PSScriptRoot "DashboardRuntimeSmokeTest.java"
& javac -encoding UTF-8 -cp $classpath -d $buildDirectory $testSource
if ($LASTEXITCODE -ne 0) {
    throw "Dashboard smoke-test compilation failed."
}

Push-Location $projectRoot
try {
    & java "-Dlibrary.db.path=$databaseCopy" `
        -cp "$buildDirectory;$classpath" DashboardRuntimeSmokeTest $screenshots
    if ($LASTEXITCODE -ne 0) {
        throw "Dashboard runtime smoke test failed with exit code $LASTEXITCODE."
    }
} finally {
    Pop-Location
}

Write-Output "Temporary database and screenshots are in $temporaryDirectory"
