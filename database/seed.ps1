# Fills EcoLoop with demo data through the REST API (not raw SQL), so every business rule runs.
# Run against an empty database while the backend is up:
#   powershell -ExecutionPolicy Bypass -File database\seed.ps1
#   powershell -ExecutionPolicy Bypass -File database\seed.ps1 -BaseUrl http://localhost:8080/api/v1
# The shipped order waits for the simulated courier; start the backend with
# COURIER_STAGE_SECONDS=1 to finish in about two minutes.
param(
    [string]$BaseUrl = "http://localhost:8080/api/v1",
    [int]$DeliveryTimeoutSeconds = 300
)

$ErrorActionPreference = "Stop"
$DemoPassword = "password123"   # demo accounts only, never for production

function Invoke-Eco {
    param([string]$Method, [string]$Path, $Body = $null, [string]$Token = $null, [switch]$Idempotent)
    $headers = @{}
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    if ($Idempotent) { $headers["Idempotency-Key"] = [guid]::NewGuid().ToString() }
    $params = @{ Method = $Method; Uri = "$BaseUrl$Path"; Headers = $headers; ContentType = "application/json; charset=utf-8" }
    if ($null -ne $Body) { $params["Body"] = [Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 6 -Compress)) }
    (Invoke-RestMethod @params).data
}

function Get-Account {
    param([string]$Name, [string]$Email, [string]$District)
    try {
        $auth = Invoke-Eco POST "/auth/register" @{ name = $Name; email = $Email; password = $DemoPassword; city = "DKI Jakarta"; district = $District }
        Write-Host "Registered : $Email"
    } catch {
        $auth = Invoke-Eco POST "/auth/login" @{ email = $Email; password = $DemoPassword }
        Write-Host "Logged in  : $Email (already registered)"
    }
    $auth
}

$sari = Get-Account "Sari Konveksi" "sari@ecoloop.demo" "Jakarta Selatan"
$budi = Get-Account "Budi Kriya" "budi@ecoloop.demo" "Jakarta Timur"

$cat = @{
    Kain   = "00000000-0000-0000-0000-000000000001"
    Kardus = "00000000-0000-0000-0000-000000000002"
    Botol  = "00000000-0000-0000-0000-000000000003"
    Kayu   = "00000000-0000-0000-0000-000000000004"
}

function New-Listing($owner, $category, $title, $description, $kg, $district, $price, $minKg) {
    $listing = Invoke-Eco POST "/listings" @{
        categoryId = $category; title = $title; description = $description; totalKg = $kg; district = $district
        pricePerKg = $price; minOrderKg = $minKg; allowShip = $true; allowMeetup = $true; photos = @()
    } $owner.token
    Write-Host ("Listing    : {0} ({1} kg, Rp{2}/kg)" -f $listing.title, $listing.totalKg, $listing.pricePerKg)
    $listing
}

$kain   = New-Listing $sari $cat.Kain   "Kain perca katun warna-warni" "Sisa potongan katun dari produksi kemeja, bersih dan kering. Cocok untuk patchwork atau keset." 12.50 "Jakarta Selatan" 8000 1
$denim  = New-Listing $sari $cat.Kain   "Perca denim biru" "Potongan denim ukuran 10-40 cm, tanpa kancing logam." 6.00 "Jakarta Selatan" 8000 1
$kardus = New-Listing $sari $cat.Kardus "Kardus packing double wall" "Kardus bekas kiriman bahan, kokoh, sudah dilipat rapi." 20.00 "Jakarta Selatan" 2000 1
$hdpe   = New-Listing $sari $cat.Botol  "Botol plastik HDPE warna" "Botol bekas sabun cair yang sudah dibilas, untuk ecobrick atau kerajinan." 4.20 "Jakarta Pusat" 4000 1
$pet    = New-Listing $budi $cat.Botol  "Botol PET 600 ml bersih" "Botol air mineral bekas acara komunitas, sudah dicuci dan tanpa label." 8.75 "Jakarta Timur" 4000 1
$kayu   = New-Listing $budi $cat.Kayu   "Potongan kayu pinus palet" "Sisa bongkar palet, paku sudah dicabut. Panjang 30-80 cm." 15.00 "Jakarta Timur" 3000 1

function New-PaidOrder($buyer, $seller, $listing, $kg, $method, $address) {
    $body = @{ items = @(@{ listingId = $listing.id; kg = $kg }); methods = @{ $seller.user.id = $method } }
    if ($address) { $body.shipAddress = $address }
    $checkout = Invoke-Eco POST "/checkouts" $body $buyer.token -Idempotent
    Invoke-Eco POST "/checkouts/$($checkout.id)/pay" @{ method = "QRIS"; simulateOutcome = "SUCCESS" } $buyer.token | Out-Null
    $order = (Invoke-Eco GET "/orders?view=selling" $null $seller.token) | Where-Object { $_.checkoutId -eq $checkout.id } | Select-Object -First 1
    Invoke-Eco POST "/orders/$($order.id)/confirm" $null $seller.token | Out-Null
    $order
}

# 1. Meetup: Budi buys 4 kg of fabric, the scale shows 3.8 kg, the difference goes back to Budi.
$meetup = New-PaidOrder $budi $sari $kain 4.00 "MEETUP" $null
$token = Invoke-Eco POST "/orders/$($meetup.id)/handover-token" $null $budi.token
$item = (Invoke-Eco GET "/orders/$($meetup.id)" $null $sari.token).items[0]
$done = Invoke-Eco POST "/orders/$($meetup.id)/handover" @{ token = $token.token; items = @(@{ itemId = $item.id; actualKg = 3.80 }) } $sari.token
Write-Host ("Meetup     : {0} {1}, weighed 3.8 of 4 kg, refund Rp{2}" -f $kain.title, $done.status, $done.refundedAmount)

# 2. Shipping: Sari buys 3 kg of PET bottles, the simulated courier delivers, Sari confirms receipt.
$shipped = New-PaidOrder $sari $budi $pet 3.00 "SHIP" "Jl. Contoh Konveksi No. 12, Kebayoran Baru, Jakarta Selatan"
Invoke-Eco POST "/orders/$($shipped.id)/ship" $null $budi.token | Out-Null
Write-Host "Shipping   : waiting for the simulated courier (up to $DeliveryTimeoutSeconds s)..."
$deadline = (Get-Date).AddSeconds($DeliveryTimeoutSeconds)
do {
    Start-Sleep -Seconds 5
    $status = (Invoke-Eco GET "/orders/$($shipped.id)" $null $sari.token).status
} while ($status -ne "DELIVERED" -and (Get-Date) -lt $deadline)
if ($status -ne "DELIVERED") { throw "Courier did not deliver in time (status $status). Start the backend with COURIER_STAGE_SECONDS=1." }
$received = Invoke-Eco POST "/orders/$($shipped.id)/receive" $null $sari.token
Write-Host ("Shipping   : {0} {1}" -f $pet.title, $received.status)

Write-Host ""
Write-Host "Done. Demo accounts (password: $DemoPassword):"
Write-Host "  - sari@ecoloop.demo  (Jakarta Selatan)"
Write-Host "  - budi@ecoloop.demo  (Jakarta Timur)"
