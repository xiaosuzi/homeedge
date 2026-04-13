#!/usr/bin/env pwsh
# HomeEdge Cluster Deployment Script
# Purpose: Deploy HomeEdge in cluster mode for 100K+ devices

param(
    [switch]$Start,
    [switch]$Stop,
    [switch]$Restart,
    [switch]$Status,
    [switch]$Logs,
    [switch]$Scale,
    [int]$Instances = 2
)

$ErrorActionPreference = "Stop"

$COMPOSE_FILE = "docker-compose.cluster.yml"
$PROJECT_NAME = "homeedge"

function Write-Header {
    param([string]$Title)
    Write-Host ""
    Write-Host "========================================" -ForegroundColor Cyan
    Write-Host " $Title" -ForegroundColor Cyan
    Write-Host "========================================" -ForegroundColor Cyan
    Write-Host ""
}

function Test-Environment {
    Write-Header "Checking Environment"

    $dockerVersion = docker --version 2>$null
    if (-not $dockerVersion) {
        Write-Error "Docker is not installed or not running"
        exit 1
    }
    Write-Host "[OK] Docker: $dockerVersion" -ForegroundColor Green

    $composeVersion = docker compose version 2>$null
    if (-not $composeVersion) {
        Write-Error "Docker Compose is not installed"
        exit 1
    }
    Write-Host "[OK] Docker Compose: $composeVersion" -ForegroundColor Green

    $envFile = ".env"
    if (-not (Test-Path $envFile)) {
        Write-Warning ".env file not found. Copying from .env.example..."
        Copy-Item "cloud-server/.env.example" $envFile -Force
        Write-Host "[INFO] Please edit $envFile with your configuration" -ForegroundColor Yellow
    } else {
        Write-Host "[OK] .env file found" -ForegroundColor Green
    }

    if (-not (Test-Path "nginx/nginx-cluster.conf")) {
        Write-Error "nginx-cluster.conf not found"
        exit 1
    }

    Write-Host ""
}

function Start-Cluster {
    Write-Header "Starting HomeEdge Cluster"

    if (-not (Test-Path ".env")) {
        Write-Error ".env file not configured. Please edit .env first."
        exit 1
    }

    Write-Host "[INFO] Pulling latest images..." -ForegroundColor Yellow
    docker compose -f $COMPOSE_FILE pull

    Write-Host "[INFO] Starting cluster services..." -ForegroundColor Yellow
    docker compose -f $COMPOSE_FILE up -d

    Write-Host "[INFO] Waiting for services to be healthy..." -ForegroundColor Yellow
    Start-Sleep -Seconds 15

    $services = @("server-primary", "nginx-lb", "postgres-primary", "redis-cluster")

    foreach ($service in $services) {
        $status = docker inspect --format='{{.State.Health.Status}}' $service 2>$null
        if ($status -eq "healthy") {
            Write-Host "[OK] $service is healthy" -ForegroundColor Green
        } else {
            Write-Host "[WARN] $service status: $status" -ForegroundColor Yellow
        }
    }

    Write-Host ""
    Write-Host "Cluster started successfully!" -ForegroundColor Green
    Write-Host ""
    Write-Host "Access URLs:" -ForegroundColor Cyan
    Write-Host "  - Web UI:        http://localhost"
    Write-Host "  - Admin Panel:   http://localhost/admin.html"
    Write-Host "  - Health Check:  http://localhost/health"
    Write-Host "  - Metrics:       http://localhost:9090 (Prometheus)"
    Write-Host ""
}

function Stop-Cluster {
    Write-Header "Stopping HomeEdge Cluster"

    Write-Host "[INFO] Stopping services..." -ForegroundColor Yellow
    docker compose -f $COMPOSE_FILE down

    Write-Host "[OK] Cluster stopped" -ForegroundColor Green
}

function Restart-Cluster {
    Write-Header "Restarting HomeEdge Cluster"

    Stop-Cluster
    Start-Sleep -Seconds 5
    Start-Cluster
}

function Show-Status {
    Write-Header "HomeEdge Cluster Status"

    Write-Host "Services:" -ForegroundColor Cyan
    docker compose -f $COMPOSE_FILE ps

    Write-Host ""
    Write-Host "Cluster Statistics:" -ForegroundColor Cyan
    try {
        $health = Invoke-RestMethod -Uri "http://localhost/api/admin/stats" -TimeoutSec 5
        if ($health.success) {
            $stats = $health.stats
            Write-Host "  Total Devices:  $($stats.totalDevices)"
            Write-Host "  Online Devices: $($stats.onlineDevices)"
            if ($stats.cluster) {
                Write-Host "  Cluster Instances: $($stats.cluster.totalInstances)"
                Write-Host "  Total Connections: $($stats.cluster.totalConnections)"
            }
        }
    } catch {
        Write-Host "  [INFO] Unable to fetch cluster stats" -ForegroundColor Yellow
    }

    Write-Host ""
    Write-Host "Database Pool Status:" -ForegroundColor Cyan
    if ($health.stats.database) {
        $db = $health.stats.database.primary
        Write-Host "  Total:   $($db.total)"
        Write-Host "  Idle:    $($db.idle)"
        Write-Host "  Waiting: $($db.waiting)"
    }
}

function Show-Logs {
    param([int]$Lines = 50)

    Write-Header "HomeEdge Cluster Logs (Last $Lines lines)"

    if ($args.Count -gt 0) {
        $service = $args[0]
        docker compose -f $COMPOSE_FILE logs --tail=$Lines $service
    } else {
        docker compose -f $COMPOSE_FILE logs --tail=$Lines
    }
}

function Scale-Servers {
    param([int]$Count)

    Write-Header "Scaling Server Instances"

    Write-Host "[INFO] Scaling to $Count server replicas..." -ForegroundColor Yellow
    docker compose -f $COMPOSE_FILE up -d --scale server-primary=$Count

    Write-Host "[OK] Scaled to $Count instances" -ForegroundColor Green
}

function Show-Help {
    Write-Host @"
HomeEdge Cluster Deployment Script

Usage: .\deploy-cluster.ps1 [command]

Commands:
  -Start          Start the cluster
  -Stop           Stop the cluster
  -Restart        Restart the cluster
  -Status         Show cluster status
  -Logs [svc]     Show logs (optionally for specific service)
  -Scale N        Scale to N server instances
  -Help           Show this help message

Examples:
  .\deploy-cluster.ps1 -Start
  .\deploy-cluster.ps1 -Status
  .\deploy-cluster.ps1 -Logs server-primary
  .\deploy-cluster.ps1 -Scale 5

"@
}

Write-Header "HomeEdge Remote - Cluster Deployment v5.0.0"

Test-Environment

switch ($true) {
    $Start     { Start-Cluster }
    $Stop      { Stop-Cluster }
    $Restart   { Restart-Cluster }
    $Status    { Show-Status }
    $Logs      { Show-Logs @args }
    $Scale     { Scale-Servers -Count $Instances }
    default    { Show-Help }
}