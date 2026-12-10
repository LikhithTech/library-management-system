$ErrorActionPreference = "Stop"

$projectRoot = $PSScriptRoot
$sourceRoot = Join-Path $projectRoot "src"
$libraryDirectory = Join-Path $projectRoot "lib"
$outputDirectory = Join-Path $projectRoot "bin"

$javac = Get-Command "javac" -ErrorAction SilentlyContinue
if (-not $javac) {
    throw "Java Development Kit not found. Install JDK 17 or newer and add javac to PATH."
}
if (-not (Test-Path -LiteralPath $libraryDirectory -PathType Container)) {
    throw "Dependency directory not found: $libraryDirectory"
}

$javaSources = @(Get-ChildItem -Path $sourceRoot -Recurse -Filter "*.java" |
    ForEach-Object { $_.FullName })
if ($javaSources.Count -eq 0) {
    throw "No Java source files found in $sourceRoot"
}

New-Item -ItemType Directory -Force -Path $outputDirectory | Out-Null
Get-ChildItem -Path $outputDirectory -Recurse -Filter "*.class" |
    Remove-Item -Force
$classpath = Join-Path $libraryDirectory "*"
& $javac.Source -encoding UTF-8 -cp $classpath -d $outputDirectory $javaSources
if ($LASTEXITCODE -ne 0) {
    throw "Application compilation failed with exit code $LASTEXITCODE."
}

Write-Output "Build successful. Compiled $($javaSources.Count) Java source files into bin\."
