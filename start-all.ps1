<#
.SYNOPSIS
  Levanta todo RutaExpress en orden: red -> RabbitMQ (infra/mq) -> Kafka (infra/kafka) -> apps.

.EXAMPLE
  .\start-all.ps1           # levanta todo
  .\start-all.ps1 -Build    # ademas recompila las imagenes de los microservicios
#>
param(
    [switch]$Build,
    [int]$TimeoutSeconds = 300
)

$Network     = 'rutaexpress-net'
$MqCompose   = Join-Path $PSScriptRoot 'infra\mq\compose.yml'
$KafkaCompose = Join-Path $PSScriptRoot 'infra\kafka\compose.yml'
$AppsCompose = Join-Path $PSScriptRoot 'docker-compose.yml'

function Assert-LastExit([string]$Step) {
    if ($LASTEXITCODE -ne 0) {
        Write-Host "ERROR en: $Step (codigo $LASTEXITCODE)" -ForegroundColor Red
        exit 1
    }
}

# Espera a que todos los contenedores indicados reporten health = healthy.
function Wait-Healthy([string[]]$Containers, [int]$Timeout) {
    $deadline = (Get-Date).AddSeconds($Timeout)
    while ($true) {
        $pending = @()
        foreach ($c in $Containers) {
            $status = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $c
            if ($status -ne 'healthy') { $pending += "$c=$status" }
        }
        if ($pending.Count -eq 0) {
            Write-Host ("  Sanos: " + ($Containers -join ', ')) -ForegroundColor Green
            return
        }
        if ((Get-Date) -gt $deadline) {
            Write-Host ("Tiempo agotado esperando: " + ($pending -join ', ')) -ForegroundColor Red
            exit 1
        }
        Write-Host ("  Esperando: " + ($pending -join ', '))
        Start-Sleep -Seconds 5
    }
}

# 1. Red externa compartida
$existing = docker network ls --filter "name=^$Network$" --format '{{.Name}}'
if ($existing -ne $Network) {
    Write-Host "Creando red $Network..." -ForegroundColor Cyan
    docker network create $Network | Out-Null
    Assert-LastExit "docker network create $Network"
} else {
    Write-Host "Red $Network ya existe." -ForegroundColor Cyan
}

# 2. RabbitMQ (cluster de 2 nodos + politica HA)
Write-Host "Levantando RabbitMQ (infra/mq)..." -ForegroundColor Cyan
docker compose -f $MqCompose up -d
Assert-LastExit 'compose up infra/mq'

# 3. Kafka (Zookeeper x3 + 3 brokers + Kafka-UI)
Write-Host "Levantando Kafka (infra/kafka)..." -ForegroundColor Cyan
# Tras un reinicio rapido, un broker puede fallar una vez mientras Zookeeper
# expira su sesion anterior (NodeExists /brokers/ids/N); el broker se reinicia
# solo (restart: on-failure) y aqui se reintenta el "up" para kafka-ui.
$kafkaUp = $false
foreach ($attempt in 1..3) {
    docker compose -f $KafkaCompose up -d
    if ($LASTEXITCODE -eq 0) { $kafkaUp = $true; break }
    Write-Host "  Intento $attempt de levantar Kafka fallo; reintento en 20 s..." -ForegroundColor Yellow
    Start-Sleep -Seconds 20
}
if (-not $kafkaUp) {
    Write-Host "ERROR en: compose up infra/kafka (3 intentos)" -ForegroundColor Red
    exit 1
}

Write-Host "Esperando a que los 3 brokers esten sanos..." -ForegroundColor Cyan
Wait-Healthy @('rutaexpress-kafka-1', 'rutaexpress-kafka-2', 'rutaexpress-kafka-3') $TimeoutSeconds

Write-Host "Esperando a que el cluster RabbitMQ este sano..." -ForegroundColor Cyan
Wait-Healthy @('rabbit1', 'rabbit2') $TimeoutSeconds

# 4. Apps (MySQL + microservicios)
Write-Host "Levantando apps (docker-compose.yml)..." -ForegroundColor Cyan
if ($Build) {
    docker compose -f $AppsCompose up -d --build
} else {
    docker compose -f $AppsCompose up -d
}
Assert-LastExit 'compose up apps'

Write-Host ""
Write-Host "RutaExpress arriba:" -ForegroundColor Green
Write-Host "  BFF            http://localhost:8080"
Write-Host "  RabbitMQ UI    http://localhost:15672 / http://localhost:15673 (admin / admin123)"
Write-Host "  Kafka-UI       http://localhost:8086"
