[CmdletBinding(SupportsShouldProcess)]
param()

. "$PSScriptRoot/dev-common.ps1"
$lock = Open-DevLock
try {
    foreach ($name in 'frontend','backend') {
        $process = Get-DevProcess $name
        if ($process -and $PSCmdlet.ShouldProcess("$name (PID $($process.Id))", 'Stop tracked dev process')) {
            $process | Stop-Process
            Write-Host "Stopped $name."
        } elseif (!$process) { Write-Host "No matching tracked $name process." }
    }
} finally { $lock.Dispose() }
