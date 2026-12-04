$ErrorActionPreference = 'Stop'
$envPath = Join-Path (Split-Path -Parent $PSScriptRoot) '.env'
if (Test-Path -LiteralPath $envPath) {
    Write-Output '.env already exists. Its settings were kept.'
    return
}

$random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $settings = Get-Content -LiteralPath (Join-Path (Split-Path -Parent $PSScriptRoot) '.env.example') |
        ForEach-Object {
            if ($_ -match '^(\w+(?:_PASSWORD|_SECRET))=$') {
                $key = $Matches[1]
                $bytes = [byte[]]::new(36)
                $random.GetBytes($bytes)
                "$key=$([Convert]::ToBase64String($bytes))"
            } else {
                $_
            }
        }
    $stream = [System.IO.File]::Open($envPath, 'CreateNew', 'Write')
    try {
        $writer = [System.IO.StreamWriter]::new($stream)
        $writer.WriteLine(($settings -join "`n"))
        $writer.Dispose()
    } finally {
        $stream.Dispose()
    }
    Write-Output 'Created .env with randomly generated credentials.'
} finally {
    $random.Dispose()
}
