#!/usr/bin/env bash
# ─────────────────────────────────────────────────────────────────────────────
# BFSI Payment System — End-to-end API smoke test
# Requires: curl, jq
# Usage: ./scripts/test-api.sh
# ─────────────────────────────────────────────────────────────────────────────
set -euo pipefail

GW="http://localhost:8080"
GREEN='\033[0;32m'; RED='\033[0;31m'; YELLOW='\033[1;33m'; NC='\033[0m'

pass() { echo -e "${GREEN}[PASS]${NC} $*"; }
fail() { echo -e "${RED}[FAIL]${NC} $*"; }
info() { echo -e "${YELLOW}[TEST]${NC} $*"; }

FAILURES=0

assert_status() {
    local expected=$1 actual=$2 test_name=$3
    if [ "$actual" -eq "$expected" ]; then
        pass "$test_name (HTTP $actual)"
    else
        fail "$test_name — expected HTTP $expected, got $actual"
        FAILURES=$((FAILURES + 1))
    fi
}

echo ""
echo "══════════════════════════════════════════════════"
echo "  BFSI Payment System — API Smoke Test"
echo "══════════════════════════════════════════════════"
echo ""

# ── 1. Auth: login ────────────────────────────────────────────────────────────
info "1. Login as alice"
RESPONSE=$(curl -s -w "\n%{http_code}" -X POST "$GW/api/v1/auth/login" \
    -H "Content-Type: application/json" \
    -d '{"username":"alice","password":"alice123"}')
HTTP_CODE=$(echo "$RESPONSE" | tail -1)
BODY=$(echo "$RESPONSE" | head -n -1)
assert_status 200 "$HTTP_CODE" "Auth login"
TOKEN=$(echo "$BODY" | python3 -c "import sys,json; print(json.load(sys.stdin)['accessToken'])" 2>/dev/null || echo "")
[ -z "$TOKEN" ] && { fail "Could not extract JWT token"; FAILURES=$((FAILURES + 1)); }

# ── 2. Auth: invalid credentials ─────────────────────────────────────────────
info "2. Login with wrong password"
CODE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$GW/api/v1/auth/login" \
    -H "Content-Type: application/json" \
    -d '{"username":"alice","password":"wrong"}')
assert_status 401 "$CODE" "Auth invalid credentials"

# ── 3. Accounts: list all ────────────────────────────────────────────────────
info "3. List accounts"
CODE=$(curl -s -o /dev/null -w "%{http_code}" "$GW/api/v1/accounts" \
    -H "Authorization: Bearer $TOKEN")
assert_status 200 "$CODE" "List accounts"

# ── 4. Account: get balance ───────────────────────────────────────────────────
info "4. Get balance for alice (acc-alice-001)"
BALANCE_RESP=$(curl -s -w "\n%{http_code}" "$GW/api/v1/accounts/acc-alice-001/balance" \
    -H "Authorization: Bearer $TOKEN")
CODE=$(echo "$BALANCE_RESP" | tail -1)
assert_status 200 "$CODE" "Get balance (alice)"
BALANCE=$(echo "$BALANCE_RESP" | head -n -1 | python3 -c "import sys,json; print(json.load(sys.stdin)['balance'])" 2>/dev/null || echo "N/A")
echo "        Balance: ZAR $BALANCE"

# ── 5. Transaction: successful payment ───────────────────────────────────────
IDEM_KEY="TEST-$(date +%s)-$(shuf -i 1000-9999 -n 1)"
info "5. Send payment alice -> bob (idempotency-key: $IDEM_KEY)"
TXN_RESP=$(curl -s -w "\n%{http_code}" -X POST "$GW/api/v1/transactions" \
    -H "Authorization: Bearer $TOKEN" \
    -H "Content-Type: application/json" \
    -d "{
        \"idempotencyKey\": \"$IDEM_KEY\",
        \"fromAccountId\": \"acc-alice-001\",
        \"toAccountId\":   \"acc-bob-002\",
        \"amount\":        500.00,
        \"currency\":      \"ZAR\",
        \"reference\":     \"Smoke test payment\"
    }")
CODE=$(echo "$TXN_RESP" | tail -1)
assert_status 201 "$CODE" "Payment: alice -> bob ZAR 500"
TXN_ID=$(echo "$TXN_RESP" | head -n -1 | python3 -c "import sys,json; print(json.load(sys.stdin)['transactionId'])" 2>/dev/null || echo "")
STATUS=$(echo "$TXN_RESP" | head -n -1 | python3 -c "import sys,json; print(json.load(sys.stdin)['status'])" 2>/dev/null || echo "")
echo "        Transaction ID: $TXN_ID"
echo "        Status: $STATUS"

# ── 6. Idempotency: replay same key ──────────────────────────────────────────
info "6. Replay same payment (idempotency test)"
CODE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$GW/api/v1/transactions" \
    -H "Authorization: Bearer $TOKEN" \
    -H "Content-Type: application/json" \
    -d "{
        \"idempotencyKey\": \"$IDEM_KEY\",
        \"fromAccountId\": \"acc-alice-001\",
        \"toAccountId\":   \"acc-bob-002\",
        \"amount\":        500.00,
        \"currency\":      \"ZAR\"
    }")
assert_status 200 "$CODE" "Idempotent replay returns 200 (not 201)"

# ── 7. Insufficient funds ────────────────────────────────────────────────────
info "7. Insufficient funds (attempt ZAR 9,999,999)"
CODE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$GW/api/v1/transactions" \
    -H "Authorization: Bearer $TOKEN" \
    -H "Content-Type: application/json" \
    -d "{
        \"idempotencyKey\": \"TEST-INSUF-$(date +%s)\",
        \"fromAccountId\": \"acc-alice-001\",
        \"toAccountId\":   \"acc-bob-002\",
        \"amount\":        9999999.00,
        \"currency\":      \"ZAR\"
    }")
# Expect 422 Unprocessable Entity (failed transaction is still persisted)
assert_status 422 "$CODE" "Insufficient funds returns 422"

# ── 8. Transaction lookup ─────────────────────────────────────────────────────
if [ -n "$TXN_ID" ]; then
    info "8. Retrieve transaction by ID"
    CODE=$(curl -s -o /dev/null -w "%{http_code}" "$GW/api/v1/transactions/$TXN_ID" \
        -H "Authorization: Bearer $TOKEN")
    assert_status 200 "$CODE" "Get transaction by ID"
fi

# ── 9. Transaction history ────────────────────────────────────────────────────
info "9. Get transaction history for alice"
CODE=$(curl -s -o /dev/null -w "%{http_code}" \
    "$GW/api/v1/transactions/account/acc-alice-001?page=0&size=10" \
    -H "Authorization: Bearer $TOKEN")
assert_status 200 "$CODE" "Transaction history"

# ── 10. Unauthenticated access ────────────────────────────────────────────────
info "10. Reject unauthenticated request"
CODE=$(curl -s -o /dev/null -w "%{http_code}" "$GW/api/v1/accounts")
assert_status 401 "$CODE" "Unauthenticated access rejected"

# ── Summary ───────────────────────────────────────────────────────────────────
echo ""
echo "══════════════════════════════════════════════════"
if [ $FAILURES -eq 0 ]; then
    echo -e "${GREEN}  All tests passed${NC}"
else
    echo -e "${RED}  $FAILURES test(s) failed${NC}"
fi
echo "══════════════════════════════════════════════════"
echo ""
exit $FAILURES
