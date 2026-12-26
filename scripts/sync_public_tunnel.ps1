param(
    [ValidateSet("localtunnel", "cloudflared", "lan")]
    [string]$Mode = "localtunnel",
    [switch]$RebuildApk
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$RepoRoot = Split-Path -Parent $PSScriptRoot
$AndroidDir = Join-Path $RepoRoot "android-client"
$LocalPropsPath = Join-Path $AndroidDir "local.properties"

function Get-LocalLanUrl {
    $ips = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
        Where-Object {
            $_.IPAddress -notlike "127.*" -and
            $_.IPAddress -notlike "169.254.*" -and
            $_.InterfaceAlias -notmatch "vEthernet|Docker|WSL|VMware|VirtualBox|Loopback"
        } |
        Sort-Object { if ($_.IPAddress -like "192.168.*") { 0 } else { 1 } }
    if (-not $ips) {
        throw "Could not detect an active LAN IPv4 address."
    }
    return "http://$($ips[0].IPAddress):8000"
}

Push-Location $RepoRoot
try {
    $tunnelUrl = $null
    if ($Mode -eq "lan") {
        $tunnelUrl = Get-LocalLanUrl
        Write-Host "[1/4] LAN fallback mode selected. Using: $tunnelUrl"
    } elseif ($Mode -eq "cloudflared") {
        if (-not (Get-Command cloudflared -ErrorAction SilentlyContinue)) {
            throw "cloudflared CLI not found on PATH. Install Cloudflare Tunnel or use -Mode lan / -Mode localtunnel."
        }
        Write-Host "[1/4] Starting Cloudflare Quick Tunnel (cloudflared)..."
        $logFile = Join-Path $env:TEMP "ailang-cloudflared.log"
        if (Test-Path $logFile) { Remove-Item $logFile -Force }
        Start-Process -FilePath "cloudflared" -ArgumentList @("tunnel", "--url", "http://127.0.0.1:8000", "--no-autoupdate") -RedirectStandardError $logFile -WindowStyle Hidden | Out-Null
        for ($i = 0; $i -lt 30; $i++) {
            if (Test-Path $logFile) {
                $logs = Get-Content $logFile -Raw -ErrorAction SilentlyContinue
                $m = [regex]::Match($logs, "https://[a-z0-9-]+\.trycloudflare\.com")
                if ($m.Success) {
                    $tunnelUrl = $m.Value.Trim()
                    break
                }
            }
            Start-Sleep -Seconds 1
        }
        if (-not $tunnelUrl) {
            throw "Could not detect trycloudflare.com URL in $logFile"
        }
    } else {
        Write-Host "[1/4] Starting Localtunnel container (ailang-tunnel)..."
        $prevPref = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try {
            docker compose up -d --build tunnel 2>&1 | Out-Null
        } finally {
            $ErrorActionPreference = $prevPref
        }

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
            throw "Could not find a public tunnel URL in 'docker logs ailang-tunnel'. Try -Mode cloudflared or -Mode lan."
        }
    }
    Write-Host "[2/4] Detected API URL ($Mode): $tunnelUrl"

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
