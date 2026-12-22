# CampusDash end-to-end demo: one order from registration to delivery, entirely through the API Gateway.
# Start the services first (scripts\start-all.ps1), then:
#   powershell -ExecutionPolicy Bypass -File F:\Aspects\Project1\scripts\demo.ps1

$Gateway = "http://localhost:8080"
$script:Failures = 0
$run = Get-Random -Minimum 1000 -Maximum 9999   # new campus IDs on every run

function Step([string]$text) { Write-Host ""; Write-Host "== $text" -ForegroundColor Cyan }
function Pass([string]$text) { Write-Host "   PASS  $text" -ForegroundColor Green }
function Fail([string]$text) { Write-Host "   FAIL  $text" -ForegroundColor Red; $script:Failures++ }
function Info([string]$text) { Write-Host "         $text" -ForegroundColor Gray }

# One HTTP call through the gateway. Returns the status code and the JSON body, also for errors.
function Api([string]$Method, [string]$Path, $Body = $null, [string]$Token = $null) {
    $headers = @{}
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    $call = @{ Uri = "$Gateway$Path"; Method = $Method; Headers = $headers; ContentType = "application/json";
               UseBasicParsing = $true; ErrorAction = "Stop" }
    if ($null -ne $Body) { $call["Body"] = ($Body | ConvertTo-Json -Compress) }
    try {
        $response = Invoke-WebRequest @call
        $data = $null
        if ($response.Content) { $data = $response.Content | ConvertFrom-Json }
        return [pscustomobject]@{ Status = [int]$response.StatusCode; Data = $data }
    } catch {
        if ($null -eq $_.Exception.Response) {
            Write-Host "Cannot reach $Gateway. Start the services first (scripts\start-all.ps1)." -ForegroundColor Red
            exit 1
        }
        # The error body: PowerShell 5.1 does not always fill in ErrorDetails, so read the response itself then.
        $text = $null
        if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
            $text = $_.ErrorDetails.Message
        } else {
            try {
                $reader = New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())
                $text = $reader.ReadToEnd()
            } catch { }
        }
        $data = $null
        if ($text) { try { $data = ConvertFrom-Json -InputObject $text -ErrorAction Stop } catch { } }
        return [pscustomobject]@{ Status = [int]$_.Exception.Response.StatusCode; Data = $data }
    }
}

function Expect($result, [int]$status, [string]$what) {
    if ($result.Status -eq $status) {
        Pass "$what ($status)"
    } else {
        $message = ""
        if ($result.Data -and $result.Data.message) { $message = $result.Data.message }
        Fail "${what}: expected $status, got $($result.Status) $message"
    }
    return $result.Data
}

function Login([string]$campusId, [string]$password, [string]$who) {
    $data = Expect (Api POST "/api/auth/login" @{ campusId = $campusId; password = $password }) 200 "$who logs in"
    if ($data) { return $data.token }
    return $null
}

Step "1. Admin logs in and creates a restaurant staff member and a courier (FR-02, FR-31)"
$admin = Login "ADMIN01" "admin-change-me" "admin"
$null = Expect (Api POST "/api/admin/users" @{ campusId = "STF$run"; name = "Hany"; email = "staff$run@campus.edu";
        password = "staff-pass-1"; role = "RESTAURANT_STAFF"; restaurantId = 1 } $admin) 201 "admin creates staff of restaurant 1"
$null = Expect (Api POST "/api/admin/users" @{ campusId = "CR$run"; name = "Ali"; email = "courier$run@campus.edu";
        password = "courier-pass-1"; role = "COURIER" } $admin) 201 "admin creates a courier"

Step "2. A student registers, and everyone logs in (FR-01, FR-02, FR-03)"
$null = Expect (Api POST "/api/auth/register" @{ campusId = "23P$run"; name = "Mona"; email = "mona$run@campus.edu";
        password = "student-pass-1"; customerType = "STUDENT" }) 201 "student registers"
$customer = Login "23P$run" "student-pass-1" "student"
$staff = Login "STF$run" "staff-pass-1" "restaurant staff"
$courier = Login "CR$run" "courier-pass-1" "courier"

Step "3. Security: gateway token check and SecurityAspect (FR-05, NFR-02)"
$null = Expect (Api GET "/api/users/me") 401 "no token is rejected by the gateway"
$null = Expect (Api GET "/api/users/me" $null "not-a-real-token") 401 "a fake token is rejected by the gateway"
$null = Expect (Api GET "/api/admin/users" $null $customer) 403 "a student cannot list users (@RequiresRole)"
$null = Expect (Api POST "/api/notifications" @{ orderId = 1 } $customer) 404 "internal endpoint is hidden by the gateway"
$me = Expect (Api GET "/api/users/me" $null $customer) 200 "the student sees their own profile"
if ($me) { Info "profile: $($me.campusId), role $($me.role), $($me.customerType)" }

Step "4. The student orders 2 chicken sandwiches to campus location 1 (order-service)"
$null = Expect (Api POST "/api/cart/items" @{ restaurantId = 1; menuItemId = 101; quantity = 2 } $customer) 200 "add to cart"
$order = Expect (Api POST "/api/orders" @{ locationId = 1; couponCode = "CAMPUS10" } $customer) 201 "place the order"
if (-not $order) { Write-Host "Cannot continue without an order." -ForegroundColor Red; exit 1 }
$orderId = $order.id
Info "order #$orderId is $($order.status), total $($order.total) ($($order.pricingMessage))"

Step "5. The restaurant accepts, prepares and finishes the order"
foreach ($status in "ACCEPTED", "PREPARING", "READY") {
    $updated = Expect (Api PUT "/api/orders/$orderId/status" @{ status = $status } $staff) 200 "staff sets $status"
}

Step "6. A courier takes the delivery and delivers it (delivery-service)"
$delivery = $null
for ($i = 0; $i -lt 10 -and -not $delivery; $i++) {
    $available = (Api GET "/api/deliveries/available" $null $courier).Data
    $delivery = @($available) | Where-Object { $_.orderId -eq $orderId } | Select-Object -First 1
    if (-not $delivery) { Start-Sleep -Milliseconds 500 }
}
if ($delivery) { Pass "the READY order appears in the courier's list" } else { Fail "the READY order did not reach delivery-service"; exit 1 }
$null = Expect (Api POST "/api/deliveries/$($delivery.id)/accept" $null $courier) 200 "courier accepts the delivery"
$current = Expect (Api GET "/api/orders/$orderId" $null $customer) 200 "student checks the order"
if ($current) { Info "order #$orderId is now $($current.status)" }
$null = Expect (Api PUT "/api/deliveries/$($delivery.id)/status" @{ status = "DELIVERED" } $courier) 200 "courier marks it delivered"

Step "7. The student sees the result"
$final = Expect (Api GET "/api/orders/$orderId" $null $customer) 200 "student checks the order again"
if ($final -and $final.status -eq "DELIVERED") { Pass "order #$orderId is DELIVERED" } else { Fail "order is not DELIVERED" }
$notes = Expect (Api GET "/api/notifications" $null $customer) 200 "student reads notifications"
foreach ($note in @($notes)) { if ($note) { Info $note.message } }

Write-Host ""
if ($script:Failures -eq 0) {
    Write-Host "ALL CHECKS PASSED: one order went through user-service, order-service and delivery-service, all via the gateway." -ForegroundColor Green
} else {
    Write-Host "$script:Failures CHECK(S) FAILED. The service windows show the details." -ForegroundColor Red
    exit 1
}
