$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
$testSource = Join-Path $PSScriptRoot "RepositoryScreenshotTest.java"
$screenshotDirectory = Join-Path $projectRoot "screenshots"
$temporaryDirectory = Join-Path $env:TEMP ("LibraryManagementScreenshots-" + [guid]::NewGuid())
$buildDirectory = Join-Path $temporaryDirectory "build"
$databasePath = Join-Path $temporaryDirectory "demo.db"

if (-not (Get-Command "javac" -ErrorAction SilentlyContinue) -or
    -not (Get-Command "java" -ErrorAction SilentlyContinue)) {
    throw "JDK 17 or newer is required to capture application screenshots."
}

New-Item -ItemType Directory -Force -Path $temporaryDirectory, $buildDirectory,
    $screenshotDirectory | Out-Null

try {
    & (Join-Path $projectRoot "build.ps1")
    if ($LASTEXITCODE -ne 0) {
        throw "Application build failed; screenshots were not captured."
    }

    $classpath = "bin;$(Join-Path $projectRoot 'lib\*')"
    & javac -encoding UTF-8 -cp $classpath -d $buildDirectory $testSource
    if ($LASTEXITCODE -ne 0) {
        throw "Screenshot-test compilation failed."
    }

    Push-Location $projectRoot
    try {
        & java "-Dlibrary.db.path=$databasePath" `
            -cp "$buildDirectory;$classpath" RepositoryScreenshotTest $screenshotDirectory
        if ($LASTEXITCODE -ne 0) {
            throw "Screenshot capture failed with exit code $LASTEXITCODE."
        }
    } finally {
        Pop-Location
    }
} finally {
    if (Test-Path -LiteralPath $temporaryDirectory -PathType Container) {
        Remove-Item -LiteralPath $temporaryDirectory -Recurse -Force
    }
}

Write-Output "Application-only screenshots saved in $screenshotDirectory"
