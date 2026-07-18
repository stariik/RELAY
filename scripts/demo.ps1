# Fires synthetic events at a running RELAY so the flow graphs animate immediately:
# copies sample images into the watched inbox and POSTs pings at the HTTP pipeline.
# The rss-digest pipeline feeds itself from RELAY's built-in demo feed automatically.
param(
    [int]$Count = 12,
    [string]$BaseUrl = "http://localhost:8080"
)

$root = Split-Path $PSScriptRoot -Parent

try {
    Invoke-RestMethod "$BaseUrl/api/pipelines" | Out-Null
} catch {
    Write-Host "RELAY is not reachable at $BaseUrl"
    Write-Host "start it first:  java -jar relay-server/target/relay-server-1.0.0.jar"
    exit 1
}

$images = Get-ChildItem "$root\scripts\sample-images\*.png"
$inbox = "$root\data\inbox\images"
New-Item -ItemType Directory -Force $inbox | Out-Null

Write-Host "firing $Count rounds of synthetic events at $BaseUrl ..."
for ($i = 1; $i -le $Count; $i++) {
    $img = $images[(Get-Random -Maximum $images.Count)]
    $stamp = Get-Date -Format "HHmmss"
    Copy-Item $img.FullName "$inbox\drop-$stamp-$i.png"

    $body = @{ message = "ping $i of $Count"; n = $i } | ConvertTo-Json
    try {
        Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/ingest/http-ping" `
            -ContentType "application/json" -Body $body | Out-Null
    } catch {
        # a rejected ping is fine; the flaky endpoint failing is part of the show
    }

    Write-Host ("  [{0,2}/{1}] image {2} dropped + http ping sent" -f $i, $Count, $img.Name)
    Start-Sleep -Seconds 2
}

Write-Host ""
Write-Host "done. watch the graphs:  $BaseUrl  (or http://localhost:5173 in UI dev mode)"
Write-Host "some pings will retry and a few will dead-letter - that is the demo."
