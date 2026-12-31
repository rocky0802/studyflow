$ErrorActionPreference = 'Stop'
$DevRoot = Split-Path -Parent $PSScriptRoot
$DevBackend = Join-Path $DevRoot 'backend'
$DevFrontend = Join-Path $DevRoot 'frontend'
$DevState = Join-Path $DevBackend 'target/dev-services'

function Get-DevProcess([string]$Name) {
    $file = Join-Path $DevState "$Name.json"
    if (!(Test-Path -LiteralPath $file)) { return }
    $record = Get-Content -Raw -LiteralPath $file | ConvertFrom-Json
    $process = Get-Process -Id $record.pid -ErrorAction SilentlyContinue
    if ($process -and $process.StartTime.ToUniversalTime().Ticks.ToString() -eq $record.started -and $process.Path -eq $record.exe) {
        return $process
    }
}

function Save-DevProcess([string]$Name, [System.Diagnostics.Process]$Process) {
    @{ pid = $Process.Id; started = $Process.StartTime.ToUniversalTime().Ticks.ToString(); exe = $Process.Path } |
        ConvertTo-Json | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $DevState "$Name.json")
}

function Open-DevLock {
    New-Item -ItemType Directory -Force -Path $DevState | Out-Null
    try { [IO.File]::Open((Join-Path $DevState 'services.lock'), 'OpenOrCreate', 'ReadWrite', 'None') }
    catch { throw 'Another dev-start or dev-stop command is active.' }
}

function Get-DevHealth([int]$Port) {
    try { (Invoke-RestMethod -UseBasicParsing -Uri "http://127.0.0.1:$Port/api/health" -TimeoutSec 4).status -eq 'UP' }
    catch { $false }
}

function Wait-DevHealth([string]$Name, [int]$Port, [System.Diagnostics.Process]$Process) {
    $until = [DateTime]::UtcNow.AddSeconds(90)
    do {
        if ($Process.HasExited) { throw "$Name exited. See $DevState/$Name.err.log and $DevState/$Name.out.log." }
        if (Get-DevHealth $Port) { return }
        Start-Sleep -Milliseconds 600
    } while ([DateTime]::UtcNow -lt $until)
    throw "$Name /api/health did not become ready. See $DevState/$Name.err.log and $DevState/$Name.out.log."
}
