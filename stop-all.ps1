<#
.SYNOPSIS
  Baja todo RutaExpress en orden inverso: apps -> Kafka -> RabbitMQ.
  NO borra volumenes (datos de MySQL, Zookeeper, brokers y RabbitMQ se conservan)
  ni la red rutaexpress-net.
#>

$MqCompose    = Join-Path $PSScriptRoot 'infra\mq\compose.yml'
$KafkaCompose = Join-Path $PSScriptRoot 'infra\kafka\compose.yml'
$AppsCompose  = Join-Path $PSScriptRoot 'docker-compose.yml'

$failed = $false

Write-Host "Bajando apps (docker-compose.yml)..." -ForegroundColor Cyan
docker compose -f $AppsCompose down
if ($LASTEXITCODE -ne 0) { $failed = $true }

Write-Host "Bajando Kafka (infra/kafka)..." -ForegroundColor Cyan
docker compose -f $KafkaCompose down
if ($LASTEXITCODE -ne 0) { $failed = $true }

Write-Host "Bajando RabbitMQ (infra/mq)..." -ForegroundColor Cyan
docker compose -f $MqCompose down
if ($LASTEXITCODE -ne 0) { $failed = $true }

if ($failed) {
    Write-Host "Alguno de los compose fallo al bajar (ver mensajes arriba)." -ForegroundColor Red
    exit 1
}
Write-Host "Todo abajo. Volumenes conservados." -ForegroundColor Green
