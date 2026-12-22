# CampusDash: starts every service that exists so far, each in its own PowerShell window.
# Run from anywhere:  powershell -ExecutionPolicy Bypass -File F:\Aspects\Project1\scripts\start-all.ps1
# Close a window (or press Ctrl+C in it) to stop that service.

$root = Split-Path -Parent $PSScriptRoot

# 1. The shared aspects must be in the local Maven repository before user-service can build.
$common = Join-Path $env:USERPROFILE ".m2\repository\com\example\campusdash-common\1.0.0"
if (-not (Test-Path $common)) {
    Write-Host "Installing campusdash-common (first time only)..." -ForegroundColor Cyan
    Push-Location (Join-Path $root "campusdash-common")
    if (-not (Test-Path ".mvn")) { Copy-Item (Join-Path $root "order-service\.mvn") . -Recurse }
    & .\mvnw.cmd -q install
    $ok = $LASTEXITCODE -eq 0
    Pop-Location
    if (-not $ok) { Write-Host "campusdash-common did not build. Fix that first." -ForegroundColor Red; exit 1 }
}

# 2. Maven wrapper settings for Member 2's projects (Git does not keep them for new folders).
foreach ($folder in "user-service", "api-gateway") {
    $target = Join-Path $root "$folder\.mvn"
    if (-not (Test-Path $target)) { Copy-Item (Join-Path $root "order-service\.mvn") $target -Recurse }
}

# 3. One window per service.
function Open-ServiceWindow([string]$title, [string]$folder, [string]$command) {
    $path = Join-Path $root $folder
    $script = "`$host.UI.RawUI.WindowTitle = '$title'; Set-Location '$path'; $command"
    Start-Process powershell -ArgumentList "-NoExit", "-Command", $script
}

Open-ServiceWindow "user-service 8081"     "user-service"     ".\mvnw.cmd spring-boot:run"
# h2 = in-memory database instead of SQL Server; CAMPUSDASH_MOCK=false = really call order-service
Open-ServiceWindow "delivery-service 8085" "delivery-service" "`$env:CAMPUSDASH_MOCK = 'false'; .\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=h2'"
Open-ServiceWindow "order-service 8083"    "order-service"    ".\mvnw.cmd spring-boot:run"
Open-ServiceWindow "api-gateway 8080"      "api-gateway"      ".\mvnw.cmd spring-boot:run"

# 4. Wait until each one accepts connections.
function Wait-Port([int]$port, [string]$name) {
    $deadline = (Get-Date).AddMinutes(4)
    while ((Get-Date) -lt $deadline) {
        $client = New-Object System.Net.Sockets.TcpClient
        try {
            $client.Connect("127.0.0.1", $port)
            Write-Host ("  {0,-17} ready on port {1}" -f $name, $port) -ForegroundColor Green
            return $true
        } catch {
            Start-Sleep -Seconds 2
        } finally {
            $client.Dispose()
        }
    }
    Write-Host "  $name did not start on port $port. Look at its window for the error." -ForegroundColor Red
    return $false
}

Write-Host "Waiting for the services (the first start can take a few minutes)..." -ForegroundColor Cyan
$ready = $true
foreach ($service in @(@(8081, "user-service"), @(8085, "delivery-service"), @(8083, "order-service"), @(8080, "api-gateway"))) {
    if (-not (Wait-Port $service[0] $service[1])) { $ready = $false }
}
if ($ready) {
    Write-Host ""
    Write-Host "CampusDash is running. Try the full demo:" -ForegroundColor Cyan
    Write-Host "  powershell -ExecutionPolicy Bypass -File `"$root\scripts\demo.ps1`""
}
