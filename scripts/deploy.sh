#!/usr/bin/env bash
# ─────────────────────────────────────────────────────────────────────────────
# BFSI Payment System — One-shot deploy script
# Usage: ./scripts/deploy.sh [up|down|logs|status|restart <service>]
# ─────────────────────────────────────────────────────────────────────────────
set -euo pipefail

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$PROJECT_ROOT"

RED='\033[0;31m'; GREEN='\033[0;32m'; YELLOW='\033[1;33m'; BLUE='\033[0;34m'; NC='\033[0m'
log()  { echo -e "${BLUE}[$(date +'%H:%M:%S')]${NC} $*"; }
ok()   { echo -e "${GREEN}[OK]${NC} $*"; }
warn() { echo -e "${YELLOW}[WARN]${NC} $*"; }
fail() { echo -e "${RED}[FAIL]${NC} $*"; exit 1; }

check_deps() {
    log "Checking dependencies..."
    command -v docker  >/dev/null 2>&1 || fail "docker not found"
    command -v docker  >/dev/null 2>&1 && docker compose version >/dev/null 2>&1 || \
        command -v docker-compose >/dev/null 2>&1 || fail "docker compose not found"
    ok "Dependencies OK"
}

COMPOSE="docker compose"
command -v docker >/dev/null 2>&1 && docker compose version >/dev/null 2>&1 || COMPOSE="docker-compose"

wait_healthy() {
    local service=$1
    local port=$2
    local max_attempts=30
    local attempt=0
    log "Waiting for $service on port $port..."
    until curl -sf "http://localhost:${port}/actuator/health" >/dev/null 2>&1; do
        attempt=$((attempt + 1))
        if [ $attempt -ge $max_attempts ]; then
            fail "$service did not become healthy after ${max_attempts} attempts"
        fi
        sleep 3
    done
    ok "$service is healthy"
}

cmd_up() {
    check_deps
    log "Starting infrastructure (Postgres, Redis, Kafka)..."
    $COMPOSE up -d postgres redis zookeeper kafka
    log "Waiting for infrastructure to be ready (30s)..."
    sleep 30

    log "Building and starting microservices..."
    $COMPOSE up -d --build auth-service
    sleep 10
    $COMPOSE up -d --build account-service
    sleep 10
    $COMPOSE up -d --build transaction-service
    sleep 10
    $COMPOSE up -d --build notification-service
    sleep 5
    $COMPOSE up -d --build api-gateway

    log "Checking service health..."
    wait_healthy "auth-service"         8081
    wait_healthy "account-service"      8082
    wait_healthy "transaction-service"  8083
    wait_healthy "api-gateway"          8080

    echo ""
    ok "═══════════════════════════════════════════════════"
    ok "  BFSI Payment System is running"
    ok "═══════════════════════════════════════════════════"
    echo ""
    echo "  API Gateway:          http://localhost:8080"
    echo "  Auth Service:         http://localhost:8081"
    echo "  Account Service:      http://localhost:8082"
    echo "  Transaction Service:  http://localhost:8083"
    echo "  Notification Service: http://localhost:8084"
    echo ""
    echo "  Quick test:"
    echo "  curl -s -X POST http://localhost:8080/api/v1/auth/login \\"
    echo "       -H 'Content-Type: application/json' \\"
    echo "       -d '{\"username\":\"alice\",\"password\":\"alice123\"}' | jq ."
    echo ""
}

cmd_down() {
    log "Stopping all services..."
    $COMPOSE down
    ok "All services stopped"
}

cmd_logs() {
    local service="${2:-}"
    if [ -n "$service" ]; then
        $COMPOSE logs -f "$service"
    else
        $COMPOSE logs -f
    fi
}

cmd_status() {
    $COMPOSE ps
    echo ""
    log "Health endpoints:"
    for svc_port in "api-gateway:8080" "auth-service:8081" "account-service:8082" "transaction-service:8083"; do
        svc="${svc_port%%:*}"
        port="${svc_port##*:}"
        status=$(curl -sf "http://localhost:${port}/actuator/health" 2>/dev/null | \
                 python3 -c "import sys,json; d=json.load(sys.stdin); print(d.get('status','UNKNOWN'))" 2>/dev/null || echo "UNREACHABLE")
        if [ "$status" = "UP" ]; then
            ok "  $svc: $status"
        else
            warn "  $svc: $status"
        fi
    done
}

cmd_restart() {
    local service="${2:-}"
    [ -z "$service" ] && fail "Usage: deploy.sh restart <service-name>"
    log "Restarting $service..."
    $COMPOSE up -d --build --no-deps "$service"
    ok "Restarted $service"
}

case "${1:-up}" in
    up)      cmd_up ;;
    down)    cmd_down ;;
    logs)    cmd_logs "$@" ;;
    status)  cmd_status ;;
    restart) cmd_restart "$@" ;;
    *)       echo "Usage: $0 [up|down|logs [service]|status|restart <service>]"; exit 1 ;;
esac
