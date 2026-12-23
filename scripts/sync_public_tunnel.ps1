param(
    [switch]$RebuildApk
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$RepoRoot = Split-Path -Parent $PSScriptRoot
$AndroidDir = Join-Path $RepoRoot "android-client"
$LocalPropsPath = Join-Path $AndroidDir "local.properties"

Push-Location $RepoRoot
try {
    Write-Host "[1/4] Starting Localtunnel container (ailang-tunnel)..."
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        docker compose up -d --build tunnel 2>&1 | Out-Null
    } finally {
        $ErrorActionPreference = $prevPref
    }

    $tunnelUrl = $null
    for ($i = 0; $i -lt 35; $i++) {
        $logs = cmd /c "docker logs ailang-tunnel 2>&1" | Out-String
        $foundMatches = [regex]::Matches(
            $logs,
            "https://[a-z0-9-]+\.(loca\.lt|serveousercontent\.com|serveo\.net|trycloudflare\.com|lhr\.life)"
        )
        if ($foundMatches.Count -gt 0) {
            $tunnelUrl = $foundMatches[$foundMatches.Count - 1].Value.Trim()
            break
        }
        Start-Sleep -Seconds 1
    }

    if (-not $tunnelUrl) {
        throw "Could not find a public tunnel URL in 'docker logs ailang-tunnel'."
    }
    Write-Host "[2/4] Detected Public Tunnel URL: $tunnelUrl"

    $healthy = $false
    for ($j = 0; $j -lt 20; $j++) {
        try {
            $resp = Invoke-WebRequest -Uri "$tunnelUrl/health" -Headers @{ "Bypass-Tunnel-Reminder" = "true" } -UserAgent "okhttp/4.12.0" -UseBasicParsing -TimeoutSec 6
            if ($resp.StatusCode -eq 200 -and $resp.Content -match '"status"\s*:\s*"ok"') {
                $healthy = $true
                Write-Host "[3/4] Public /health OK: $($resp.Content)"
                break
            }
        } catch {
            Start-Sleep -Seconds 2
        }
    }
    if (-not $healthy) {
        throw "Public tunnel URL $tunnelUrl did not pass /health check in time."
    }

    Write-Host "[4/4] Updating android-client/local.properties with public.api.url..."
    $lines = @()
    if (Test-Path $LocalPropsPath) {
        $lines = Get-Content -Path $LocalPropsPath -Encoding UTF8
    }
    $updated = $false
    $newLines = [System.Collections.Generic.List[string]]::new()
    foreach ($line in $lines) {
        if ($line -match '^\s*public\.api\.url\s*=') {
            if (-not $updated) {
                $newLines.Add("public.api.url=$tunnelUrl")
                $updated = $true
            }
        } else {
            $newLines.Add($line)
        }
    }
    if (-not $updated) {
        $newLines.Add("public.api.url=$tunnelUrl")
    }
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllLines($LocalPropsPath, $newLines, $utf8NoBom)

    Write-Host "Saved public.api.url=$tunnelUrl into $LocalPropsPath"

    if ($RebuildApk) {
        Write-Host "[Bonus] Rebuilding signed release APK with updated public.api.url..."
        $jbr = "C:\Program Files\Android\Android Studio\jbr"
        if (Test-Path $jbr) {
            $env:JAVA_HOME = $jbr
        }
        Push-Location $AndroidDir
        try {
            & .\gradlew.bat assembleRelease --no-daemon
            if ($LASTEXITCODE -ne 0) {
                throw "Gradle assembleRelease failed with exit code $LASTEXITCODE"
            }
        } finally {
            Pop-Location
        }
    }
} finally {
    Pop-Location
}
