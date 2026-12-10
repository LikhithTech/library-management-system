param(
    [string]$DatabasePath
)

$ErrorActionPreference = "Stop"

$projectRoot = $PSScriptRoot
$java = Get-Command "java" -ErrorAction SilentlyContinue
if (-not $java) {
    throw "Java Runtime not found. Install Java 17 or newer and add java to PATH."
}

& (Join-Path $projectRoot "build.ps1")
if ($LASTEXITCODE -ne 0) {
    throw "Build failed; application was not started."
}

$classpath = "bin;$(Join-Path $projectRoot 'lib\*')"
$previousLocation = Get-Location
try {
    Set-Location -LiteralPath $projectRoot
    if ([string]::IsNullOrWhiteSpace($DatabasePath)) {
        & $java.Source -cp $classpath Main
    } else {
        & $java.Source "-Dlibrary.db.path=$DatabasePath" -cp $classpath Main
    }
    if ($LASTEXITCODE -ne 0) {
        throw "Application exited with code $LASTEXITCODE."
    }
} finally {
    Set-Location -LiteralPath $previousLocation
}
