# CampusDash: builds and starts all six services, each in its own PowerShell window.
#   powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1
# -SkipBuild         start the jars of the last build
# -GatewayPort 8443  when another program already uses port 8080
# Close a window (or press Ctrl+C in it) to stop that service.
param([switch]$SkipBuild, [int]$GatewayPort = 8080)

$root = Split-Path -Parent $PSScriptRoot

# name, port; the gateway is last, so it is ready when the others are
$services = @(
    @("user-service", 8081), @("restaurant-service", 8082), @("payment-service", 8084),
    @("delivery-service", 8085), @("order-service", 8083), @("api-gateway", $GatewayPort)
)

function Test-Port([int]$port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try { $client.Connect("127.0.0.1", $port); return $true } catch { return $false } finally { $client.Dispose() }
}

# 1. A port in use would only show up later as an error in one of the windows.
$busy = @($services | Where-Object { Test-Port $_[1] })
if ($busy.Count -gt 0) {
    foreach ($service in $busy) {
        Write-Host "Port $($service[1]) for $($service[0]) is already in use." -ForegroundColor Red
    }
    Write-Host "Stop the old copy first. If another program uses 8080, add: -GatewayPort 8443" -ForegroundColor Yellow
    exit 1
}

# 2. Build all modules. The pom.xml of the project folder lists them.
if (-not $SkipBuild) {
    Write-Host "Building (the first time also downloads the libraries, which takes a few minutes)..." -ForegroundColor Cyan
    Push-Location $root
    & .\mvnw.cmd -q "-Dmaven.test.skip=true" package
    $ok = $LASTEXITCODE -eq 0
    Pop-Location
    if (-not $ok) { Write-Host "The build failed. The messages above show which module." -ForegroundColor Red; exit 1 }
}

# 3. One window per service. The heap limit keeps all six within the memory of a normal laptop.
foreach ($service in $services) {
    $name = $service[0]
    $port = $service[1]
    $path = Join-Path $root $name
    $jar = Get-ChildItem (Join-Path $path "target") -Filter "*.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $jar) { Write-Host "$name has no jar yet. Run this script without -SkipBuild." -ForegroundColor Red; exit 1 }
    $command = "`$host.UI.RawUI.WindowTitle = '$name $port'; Set-Location -LiteralPath '$path'; " +
            "java -Xmx256m -jar 'target\$($jar.Name)' --server.port=$port"
    # encoded, so spaces and quotes in the path cannot break the command
    $encoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($command))
    Start-Process powershell -ArgumentList "-NoExit", "-EncodedCommand", $encoded
}

# 4. Wait until each one accepts connections.
Write-Host "Waiting for the services..." -ForegroundColor Cyan
$ready = $true
foreach ($service in $services) {
    $deadline = (Get-Date).AddMinutes(4)
    while (-not (Test-Port $service[1]) -and (Get-Date) -lt $deadline) { Start-Sleep -Seconds 1 }
    if (Test-Port $service[1]) {
        Write-Host ("  {0,-18} ready on port {1}" -f $service[0], $service[1]) -ForegroundColor Green
    } else {
        Write-Host "  $($service[0]) did not start on port $($service[1]). Look at its window." -ForegroundColor Red
        $ready = $false
    }
}
if (-not $ready) { exit 1 }

Write-Host ""
Write-Host "CampusDash is running. Open https://localhost:$GatewayPort in a browser (accept the certificate warning)." -ForegroundColor Cyan
Write-Host "Or run the full demo:"
Write-Host "  powershell -ExecutionPolicy Bypass -File `"$root\scripts\demo.ps1`" -Gateway https://localhost:$GatewayPort"
