# SmartATM installer handoff. Run at the user's existing privilege level.
# Every dynamic value is passed as environment data, never PowerShell source.
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$package = $env:SMARTATM_HANDOFF_PACKAGE
$runDir = $env:SMARTATM_HANDOFF_DIRECTORY
$ready = Join-Path $runDir 'ready'
$permit = Join-Path $runDir 'permit'
$msiLog = Join-Path $runDir 'msiexec.log'
$exitCode = 1
function Log([string]$message) {
    Write-Output ((Get-Date -Format o) + ' ' + $message)
}
try {
    # Open the actual process handle before signalling readiness, not just its PID.
    $parent = Get-Process -Id ([int]$env:SMARTATM_HANDOFF_PARENT) -ErrorAction Stop
    $null = $parent.Handle
    if ($parent.HasExited) { throw 'SmartATM already exited before handoff.' }
    [System.IO.File]::WriteAllText($ready, 'ready')
    Log 'Helper ready; waiting for explicit installation authorization.'

    $deadline = [DateTime]::UtcNow.AddSeconds(30)
    while (-not [System.IO.File]::Exists($permit)) {
        if ($parent.HasExited -or [DateTime]::UtcNow -ge $deadline) {
            throw 'Installation authorization not received.'
        }
        Start-Sleep -Milliseconds 100
    }

    Log 'Authorization received; waiting for SmartATM to exit.'
    if (-not $parent.WaitForExit(90000)) {
        throw 'SmartATM did not close within 90 seconds; installation cancelled.'
    }
    if (-not [System.IO.File]::Exists($permit)) { throw 'Installation authorization revoked.' }
    Log 'SmartATM has exited. Rechecking staged installer.'
    $item = Get-Item -LiteralPath $package
    if ($item.PSIsContainer -or ($item.Attributes -band [System.IO.FileAttributes]::ReparsePoint) -or
        $item.Length -ne [long]$env:SMARTATM_HANDOFF_SIZE) {
        throw 'Staged installer size or file type rejected.'
    }
    $hash = (Get-FileHash -LiteralPath $package -Algorithm SHA256).Hash
    if (-not $hash.Equals($env:SMARTATM_HANDOFF_HASH, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw 'Staged installer SHA-256 mismatch.'
    }

    # Paths are absolute and Windows filenames cannot contain a literal double quote.
    # The only native executable is Windows Installer, never a command shell.
    $arguments = '/i "' + $package + '" /qf /norestart /L*V "' + $msiLog + '"'
    if (-not [System.IO.File]::Exists($permit)) { throw 'Installation authorization revoked.' }
    Log 'SHA-256 verified. Launching interactive Windows Installer with verbose logging.'
    $installer = Start-Process -FilePath $env:SMARTATM_HANDOFF_MSIEXEC -ArgumentList $arguments -WorkingDirectory $runDir -WindowStyle Normal -Wait -PassThru
    $exitCode = $installer.ExitCode
    switch ($exitCode) {
        0 { Log 'Windows Installer completed successfully (0).' }
        3010 { Log 'Windows Installer succeeded; manual restart required (3010).' }
        1602 { Log 'Installation cancelled by user (1602).' }
        default { Log ('Windows Installer returned code ' + $exitCode + '.') }
    }
}
catch {
    Log ('Installation not completed: ' + $_.Exception.Message)
    $exitCode = 1
}
finally {
    # Retain diagnostics, never retain the staged MSI after normal completion.
    foreach ($path in @($package, $ready, $permit)) {
        try {
            if ([System.IO.File]::Exists($path)) { Remove-Item -LiteralPath $path -Force -ErrorAction Stop }
        } catch {
            Log ('Cleanup failed: ' + $_.Exception.Message)
        }
    }
}
exit $exitCode
