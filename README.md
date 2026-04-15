# BFSI Real-Time Payment Processing System

A production-grade Java microservices architecture implementing real-time payment processing with ACID guarantees, idempotency, event-driven reliability, and PCI-DSS aligned security patterns.

---

## Architecture

```
Client
  │
  ▼
API Gateway (:8080)          ← JWT validation, rate limiting, circuit breaker
  ├── Auth Service (:8081)   ← JWT issuance / token validation
  ├── Account Service (:8082)← Balance management, ACID transfers, Redis caching
  ├── Transaction Service (:8083) ← Payment orchestration, idempotency engine
  └── Notification Service (:8084)← Kafka consumer, async notifications

Infrastructure
  ├── PostgreSQL :5432        ← Source of truth (ACID, NUMERIC(19,4) balances)
  ├── Redis :6379             ← Balance cache (5 min TTL), rate limit counters
  └── Kafka :9092             ← payment.settled / payment.failed / payment.audit
```

### BFSI Design Guarantees

| Principle | Implementation |
|---|---|
| **ACID Consistency** | `SERIALIZABLE` isolation, pessimistic row-locking, `NUMERIC(19,4)` — no floating point |
| **Idempotency** | Unique `idempotency_key` constraint in DB; duplicate requests return cached result |
| **Deadlock Prevention** | Accounts locked in canonical order (`id ASC`) within every transfer |
| **Optimistic Locking** | `@Version` on Account entity; auto-retry with exponential backoff |
| **Exactly-Once Kafka** | Idempotent producer (`ACKS=all`, `ENABLE_IDEMPOTENCE=true`), manual consumer ACK |
| **Audit Trail** | Append-only `audit_log` table + `payment.audit` Kafka topic |
| **Security** | JWT/HS256 auth, non-root Docker containers, internal endpoints protected by header |
| **High Availability** | Circuit breakers (Resilience4j), Kafka fault tolerance, Redis fail-open |
| **Cache-Aside** | Balance reads check Redis first; DB writes invalidate cache immediately |

---

## Prerequisites

- Docker Desktop 24+ with `docker compose` v2
- 4 GB RAM available for containers
- Ports free: `5432`, `6379`, `9092`, `8080-8084`

---

## Quick Start

```bash
# 1. Clone / place this directory somewhere
cd payment-system

# 2. Make scripts executable
chmod +x scripts/deploy.sh scripts/test-api.sh

# 3. Start everything (builds images, seeds DB, starts all services)
./scripts/deploy.sh up

# 4. Run the smoke test suite
./scripts/test-api.sh
```

Bring down:
```bash
./scripts/deploy.sh down
```

---

## API Reference

All endpoints are reached through the API Gateway at `http://localhost:8080`.

### Authentication

```bash
# Login — returns a JWT valid for 1 hour
curl -X POST http://localhost:8080/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"username":"alice","password":"alice123"}'

# Seed users: alice / bob / admin   passwords: alice123 / alice123 / admin123
```

All subsequent requests require:
```
Authorization: Bearer <token>
```

---

### Accounts

```bash
# List all accounts
GET /api/v1/accounts

# Get account details
GET /api/v1/accounts/{id}

# Get balance (cache-aside: Redis first, then Postgres)
GET /api/v1/accounts/{id}/balance

# Create account
POST /api/v1/accounts
{
  "ownerName":       "Jane Doe",
  "email":           "jane@example.com",
  "initialBalance":  10000.00,
  "currency":        "ZAR"
}
```

---

### Transactions

```bash
# Initiate a payment
POST /api/v1/transactions
{
  "idempotencyKey": "unique-client-generated-key",
  "fromAccountId":  "acc-alice-001",
  "toAccountId":    "acc-bob-002",
  "amount":         1500.00,
  "currency":       "ZAR",
  "reference":      "Invoice INV-2024-001"
}

# Responses:
#   201 CREATED    — new transaction settled
#   200 OK         — duplicate key, idempotent replay
#   422             — business failure (insufficient funds, inactive account)

# Get transaction by ID
GET /api/v1/transactions/{id}

# Paginated history for an account
GET /api/v1/transactions/account/{accountId}?page=0&size=20
```

#### Idempotency

The `idempotencyKey` field is your client-generated dedupe token. It must be unique per intended payment. If you retry a request using the same key, the system returns the original result — no double-debit occurs. Recommended format: `{clientId}-{timestamp}-{uuid}`.

---

## Service Management

```bash
# View logs for a specific service
./scripts/deploy.sh logs transaction-service

# Check health of all services
./scripts/deploy.sh status

# Rebuild and restart one service without downtime
./scripts/deploy.sh restart account-service
```

---

## Project Structure

```
payment-system/
├── pom.xml                          # Parent Maven POM (multi-module)
├── docker-compose.yml               # Full stack definition
├── scripts/
│   ├── init.sql                     # Postgres schema + seed data
│   ├── deploy.sh                    # Start / stop / status script
│   └── test-api.sh                  # End-to-end curl smoke tests
│
├── api-gateway/                     # Spring Cloud Gateway
│   └── src/.../filter/
│       ├── JwtAuthFilter.java       # JWT validation on every request
│       └── RateLimitFilter.java     # Redis-backed sliding window rate limiter
│
├── auth-service/                    # JWT issuance
│   └── src/.../
│       ├── service/AuthService.java # Login, token generation
│       └── util/JwtUtil.java        # HS256 sign/verify
│
├── account-service/                 # Balance management
│   └── src/.../
│       ├── model/Account.java       # Entity with @Version (optimistic lock)
│       ├── repository/AccountRepository.java  # Pessimistic lock queries
│       └── service/AccountService.java        # ACID transfer, Redis cache-aside
│
├── transaction-service/             # Payment orchestration
│   └── src/.../
│       ├── model/Transaction.java   # Entity with idempotency_key unique constraint
│       ├── service/TransactionService.java    # Core payment flow (5-step)
│       └── kafka/PaymentEventProducer.java    # Idempotent Kafka producer
│
└── notification-service/            # Async event consumer
    └── src/.../
        ├── consumer/PaymentEventConsumer.java  # Manual ACK Kafka listeners
        ├── service/NotificationService.java    # Pluggable dispatch (email/SMS/webhook)
        └── config/KafkaConsumerConfig.java     # 3-partition concurrent consumer
```

---

## Extending for Production

### Add real notifications
Replace the log statements in `NotificationService.java`:
- **Email**: add `spring-boot-starter-mail` + configure SMTP
- **SMS (South Africa)**: [Africa's Talking](https://africastalking.com) Java SDK
- **Push**: Firebase Admin SDK

### Add real users
Replace the in-memory map in `AuthService.java` with a `UserRepository` backed by Postgres. Add a `users` table with BCrypt-hashed passwords.

### Add PCI-DSS tokenization
Wrap card numbers through a tokenization vault (e.g. HashiCorp Vault Transit) before persisting. The `reference` field in `Transaction` can store the token.

### Scale horizontally
Each service is stateless — run multiple replicas behind a load balancer. The idempotency key constraint in Postgres prevents duplicate processing even under concurrent replicas. Kafka consumer groups auto-rebalance partitions across notification-service instances.

### Add Flyway migrations
Replace `ddl-auto: validate` with Flyway for safe schema evolution:
```xml
<dependency>
  <groupId>org.flywaydb</groupId>
  <artifactId>flyway-core</artifactId>
</dependency>
```
Move `init.sql` to `src/main/resources/db/migration/V1__init.sql`.

---

## Seed Accounts

| ID | Account Number | Owner | Starting Balance |
|---|---|---|---|
| `acc-alice-001` | ZA-10001-001 | Alice Nguyen  | ZAR 125,000 |
| `acc-bob-002`   | ZA-10001-002 | Bob Patel     | ZAR 82,000  |
| `acc-carol-003` | ZA-10001-003 | Carol Smith   | ZAR 50,000  |
| `acc-dave-004`  | ZA-10001-004 | Dave Okonkwo  | ZAR 200,000 |

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot 3.2, Spring Cloud Gateway 2023 |
| Persistence | PostgreSQL 16 + Spring Data JPA (Hibernate 6) |
| Cache | Redis 7 (Lettuce client, cache-aside pattern) |
| Messaging | Apache Kafka 7.6 (Confluent), Spring Kafka |
| Security | JWT HS256 (JJWT 0.12), BCrypt (strength 12) |
| Resilience | Resilience4j circuit breakers, Spring Retry |
| Build | Maven 3 (multi-module) |
| Runtime | Eclipse Temurin JRE 17 Alpine (non-root) |
| Orchestration | Docker Compose v2 |
