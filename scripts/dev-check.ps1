param(
    [ValidateRange(1,65535)][int]$BackendPort = 8080,
    [ValidateRange(1,65535)][int]$FrontendPort = 5173,
    [switch]$IsolatedH2
)

. "$PSScriptRoot/dev-common.ps1"
$missing = $false
foreach ($tool in 'java.exe','node.exe','npm.cmd','mvn.cmd') {
    $command = Get-Command $tool -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if (!$command) {
        Write-Warning "$tool not on PATH. Pass -Maven to dev-start.ps1 if Maven is installed elsewhere."
        if ($tool -in 'java.exe','node.exe') { $missing = $true }
    } else {
        $argument = if ($tool -eq 'java.exe') { '--version' } else { '-v' }
        & $command.Source $argument | Select-Object -First 1
    }
}

function Get-DevSetting([string]$Key) {
    $value = [Environment]::GetEnvironmentVariable($Key)
    if ($value) { return $value }
    $file = Join-Path $DevBackend '.env'
    if (Test-Path -LiteralPath $file) {
        $match = Select-String -LiteralPath $file -Pattern "^\s*$Key\s*=(.*)$" | Select-Object -Last 1
        if ($match) { return $match.Matches[0].Groups[1].Value.Trim() }
    }
}

if (!$IsolatedH2) {
    foreach ($key in 'DB_URL','DB_USERNAME','DB_PASSWORD','MODEL_ENCRYPTION_KEY','QDRANT_URL','MAIL_CREDENTIAL_ENCRYPTION_KEY') {
        $configured = if (Get-DevSetting $key) { 'set' } else { 'not set (check defaults/feature requirements)' }
        Write-Host "${key}: $configured"
    }
    $database = Get-DevSetting 'DB_URL'
    if ($database -match '^jdbc:mysql://(?<host>[^/?@:]+|\[[0-9a-fA-F:]+\])(?::(?<port>[0-9]+))?[/]') {
        $dbHost = $Matches.host.Trim('[',']')
        $dbPort = if ($Matches.port) { [int]$Matches.port } else { 3306 }
        $socket = [Net.Sockets.TcpClient]::new()
        try {
            $pending = $socket.ConnectAsync($dbHost, $dbPort)
            if ($pending.Wait(3000) -and $socket.Connected) { Write-Host 'Configured MySQL TCP endpoint: reachable (authentication not tested).' }
            else { Write-Warning 'Configured MySQL TCP endpoint: timed out.' }
        } catch { Write-Warning 'Configured MySQL TCP endpoint: unreachable.' }
        finally { $socket.Dispose() }
    } else { Write-Warning 'No explicit single-host MySQL DB_URL detected; JDBC authentication is checked by backend startup.' }
}
$backend = Get-DevHealth $BackendPort
$frontend = Get-DevHealth $FrontendPort
Write-Host "Backend readiness on 127.0.0.1:${BackendPort}: $backend"
Write-Host "Vite proxy readiness on 127.0.0.1:${FrontendPort}: $frontend"
if ($missing -or !$backend -or !$frontend) { exit 1 }
