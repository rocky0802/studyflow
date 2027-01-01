[CmdletBinding(SupportsShouldProcess)]
param()

$ErrorActionPreference = 'Stop'
$deploy = Join-Path (Split-Path -Parent $PSScriptRoot) 'deploy'
$destination = Join-Path $deploy '.env'
if (Test-Path -LiteralPath $destination) {
    throw 'deploy/.env already exists. Keep the existing keys.'
}
if (!$PSCmdlet.ShouldProcess($destination, 'Create deployment configuration with random secrets')) { return }

$random = [Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $lines = foreach ($line in [IO.File]::ReadAllLines((Join-Path $deploy '.env.example'))) {
        if ($line -match '^(MYSQL_ROOT_PASSWORD|DB_PASSWORD|QDRANT_API_KEY|MODEL_ENCRYPTION_KEY|MAIL_CREDENTIAL_ENCRYPTION_KEY)=$') {
            $key = $Matches[1]
            $bytes = New-Object byte[] 32
            $random.GetBytes($bytes)
            $value = if ($key -in 'MODEL_ENCRYPTION_KEY','MAIL_CREDENTIAL_ENCRYPTION_KEY') {
                [Convert]::ToBase64String($bytes)
            } else {
                [BitConverter]::ToString($bytes).Replace('-', '').ToLowerInvariant()
            }
            "$key=$value"
        } else { $line }
    }
    $content = [Text.UTF8Encoding]::new($false).GetBytes(($lines -join "`n") + "`n")
    # CreateNew also rejects a concurrent initializer rather than replacing its keys.
    $file = [IO.File]::Open($destination, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
    try { $file.Write($content, 0, $content.Length) } finally { $file.Dispose() }
} finally { $random.Dispose() }
Write-Host 'Created deploy/.env. Restrict its file permissions and back it up securely.'
