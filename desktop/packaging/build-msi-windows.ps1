# Build a Windows x64 app image and MSI with JDK 21, Maven and WiX 3.
param(
    [string]$DefaultApiUrl = ""
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

function Invoke-Checked {
    param([string]$Command, [string[]]$Arguments)
    & $Command @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Command failed with exit code $LASTEXITCODE"
    }
}

if ($env:OS -ne "Windows_NT" -or
    [System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture -ne [System.Runtime.InteropServices.Architecture]::X64) {
    throw "This script requires Windows x64."
}

# WiX 3 may be installed without its bin directory on PATH.
if (-not (Get-Command candle.exe -ErrorAction SilentlyContinue) -or
    -not (Get-Command light.exe -ErrorAction SilentlyContinue)) {
    $wixRoots = @()
    if ($env:WIX) { $wixRoots += $env:WIX }
    if (${env:ProgramFiles(x86)}) {
        $wixRoots += @(Get-ChildItem -LiteralPath ${env:ProgramFiles(x86)} -Directory -Filter "WiX Toolset v3*" -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName })
    }
    foreach ($root in $wixRoots) {
        foreach ($candidate in @($root, (Join-Path $root "bin"))) {
            if ((Test-Path -LiteralPath (Join-Path $candidate "candle.exe")) -and
                (Test-Path -LiteralPath (Join-Path $candidate "light.exe"))) {
                $env:Path = "$candidate;$env:Path"
                break
            }
        }
        if ((Get-Command candle.exe -ErrorAction SilentlyContinue) -and
            (Get-Command light.exe -ErrorAction SilentlyContinue)) { break }
    }
}

foreach ($tool in @("mvn.cmd", "jpackage.exe", "candle.exe", "light.exe")) {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) {
        throw "Required build tool not found: $tool"
    }
}

$jpackageVersion = (& jpackage.exe --version | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or $jpackageVersion -notmatch '^21([.+-]|$)') {
    throw "JDK 21 jpackage is required (found $jpackageVersion)."
}

# Deployment default only. Never embed credentials.
$DefaultApiUrl = $DefaultApiUrl.Trim().TrimEnd('/')
if ($DefaultApiUrl) {
    $uri = $null
    if ($DefaultApiUrl -match '\s' -or
        -not [Uri]::TryCreate($DefaultApiUrl, [UriKind]::Absolute, [ref]$uri) -or
        $uri.Scheme -notin @("http", "https") -or
        -not $uri.Host -or $uri.UserInfo -or $uri.Query -or $uri.Fragment) {
        throw "DefaultApiUrl must be an HTTP(S) API base URL without credentials, query, fragment, or whitespace."
    }
}

$desktopDir = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Push-Location $desktopDir
try {
    $targetDir = Join-Path $desktopDir "target"
    $inputDir = Join-Path $targetDir "packaging/input"
    $imageDir = Join-Path $targetDir "packaging/app-image"
    $msiDir = Join-Path $targetDir "packaging/msi"
    $appName = "SmartATM"

    # Keep this UUID and installation scope stable for every SmartATM MSI version.
    $upgradeUuid = "1d35af0d-a614-4ea1-b178-20b35793307f"

    Invoke-Checked -Command "mvn.cmd" -Arguments @(
        "-B", "clean", "package",
        "org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies",
        "-DincludeScope=runtime", "-DincludeTypes=jar",
        "-DoutputDirectory=$inputDir"
    )

    $appJars = @(Get-ChildItem -LiteralPath $targetDir -Filter "smartatm-desktop-*.jar" -File)
    if ($appJars.Count -ne 1) { throw "Expected exactly one SmartATM JAR." }

    $nativeJars = @(Get-ChildItem -LiteralPath $inputDir -Filter "javafx-graphics-*-win.jar" -File)
    if ($nativeJars.Count -eq 0) { throw "Windows JavaFX graphics JAR missing." }

    $mainJar = $appJars[0].Name
    $appVersion = $mainJar -replace '^smartatm-desktop-', '' -replace '\.jar$', '' -replace '-SNAPSHOT$', ''
    if ($appVersion -notmatch '^\d+\.\d+\.\d+$') {
        throw "Expected numeric major.minor.patch version (found $appVersion)."
    }

    New-Item -ItemType Directory -Path $inputDir, $imageDir, $msiDir -Force | Out-Null
    Copy-Item -LiteralPath $appJars[0].FullName -Destination (Join-Path $inputDir $mainJar)
    $runtimeModules = "java.se,jdk.unsupported,jdk.crypto.ec,jdk.localedata,jdk.charsets,jdk.zipfs,jdk.management"

    $imageArgs = @(
        "--type", "app-image", "--name", $appName, "--app-version", $appVersion,
        "--description", "SmartATM Simulator - educational ATM demonstration",
        "--vendor", "Styve Ndabo", "--input", $inputDir, "--dest", $imageDir,
        "--main-jar", $mainJar, "--main-class", "com.smartatm.desktop.SmartATMLauncher",
        "--add-modules", $runtimeModules
    )
    if ($DefaultApiUrl) {
        $imageArgs += @("--java-options", "-Dsmartatm.api.default-url=$DefaultApiUrl")
    }
    Invoke-Checked -Command "jpackage.exe" -Arguments $imageArgs

    $appImage = Join-Path $imageDir $appName
    if (-not (Test-Path -LiteralPath (Join-Path $appImage "$appName.exe")) -or
        -not (Test-Path -LiteralPath (Join-Path $appImage "runtime/lib/modules"))) {
        throw "Expected Windows launcher or bundled runtime missing."
    }

    Invoke-Checked -Command "jpackage.exe" -Arguments @(
        "--type", "msi", "--name", $appName, "--app-image", $appImage,
        "--dest", $msiDir, "--app-version", $appVersion,
        "--description", "SmartATM Simulator - educational ATM demonstration",
        "--vendor", "Styve Ndabo", "--win-per-user-install", "--win-menu",
        "--win-menu-group", $appName, "--win-shortcut", "--win-upgrade-uuid", $upgradeUuid
    )

    $installers = @(Get-ChildItem -LiteralPath $msiDir -Filter "*.msi" -File)
    if ($installers.Count -ne 1) { throw "Expected exactly one generated MSI." }
    $installer = $installers[0]
    $expectedName = "$appName-$appVersion.msi"
    if ($installer.Name -ne $expectedName) {
        Rename-Item -LiteralPath $installer.FullName -NewName $expectedName
        $installer = Get-Item -LiteralPath (Join-Path $msiDir $expectedName)
    }
    $hash = (Get-FileHash -LiteralPath $installer.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  $expectedName" | Set-Content -LiteralPath "$($installer.FullName).sha256" -Encoding ascii

    Write-Host "MSI installer: $($installer.FullName)"
    Write-Host "SHA-256: $hash"
}
finally {
    Pop-Location
}
