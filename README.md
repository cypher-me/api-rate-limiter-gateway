# Nexus API Rate Limiter Gateway

A production-grade API gateway built with **Spring Cloud Gateway** and **Redis**, providing per-client sliding-window rate limiting, JWT-based client identification, structured JSON error responses, and a management API for operational control.

---

## Table of Contents

- [Overview](#overview)
- [Architecture](#architecture)
- [Requirements](#requirements)
- [Project Structure](#project-structure)
- [Configuration](#configuration)
- [Installation & Running](#installation--running)
  - [Option A — Docker Compose (recommended)](#option-a--docker-compose-recommended)
  - [Option B — Local (bare metal)](#option-b--local-bare-metal)
- [Rate Limiting Behaviour](#rate-limiting-behaviour)
- [API Reference](#api-reference)
  - [Gateway Management API](#gateway-management-api)
  - [Proxied Backend Routes](#proxied-backend-routes)
- [Response Headers](#response-headers)
- [Error Responses](#error-responses)
- [Environment Variables](#environment-variables)
- [Testing](#testing)
- [Observability](#observability)

---

## Overview

The gateway sits in front of all backend services and enforces rate limits on every request before forwarding it downstream. Each incoming request is:

1. Intercepted by the `RateLimitGatewayFilterFactory`.
2. Identified by a unique client key (JWT subject, IP address, or API key).
3. Evaluated against a Redis counter using an atomic Lua script.
4. Either forwarded to the backend with rate-limit headers attached, or rejected with `429 Too Many Requests`.

```
Client → Gateway :8080 ←→ Redis :6379
                  ↓
          Backend :8081
```

---

## Architecture

```
gateway-service/
│
├── config/
│   ├── GatewayConfig.java          # Programmatic route table (DSL)
│   ├── RedisConfig.java            # Lettuce connection + Lua script bean
│   ├── RateLimitProperties.java    # Externalized config (@ConfigurationProperties)
│   └── SecurityConfig.java         # WebFlux security (stateless, permit-all)
│
├── filter/
│   ├── RateLimitGatewayFilterFactory.java   # Core per-request rate-limit filter
│   └── RequestLoggingFilter.java            # Global request/response logging
│
├── service/
│   ├── RateLimiterService.java     # Redis Lua script execution + fail-open
│   └── ClientKeyExtractor.java     # JWT / IP / API-key extraction
│
├── model/
│   ├── RateLimitResult.java        # Immutable evaluation result record
│   └── ErrorResponse.java          # Standardised JSON error envelope
│
├── controller/
│   └── GatewayManagementController.java     # Ops management endpoints
│
└── exception/
    └── GlobalExceptionHandler.java          # Gateway-wide error handler
```

**Rate limiting algorithm:** Fixed-window counter stored in Redis with automatic TTL expiry. Each key is namespaced as `rl:{routeId}:{clientIdentifier}`. The Lua script (`rate_limit.lua`) performs `INCR` + `EXPIRE` atomically, eliminating race conditions under concurrent load.

---

## Requirements

| Dependency | Minimum Version | Notes |
|---|---|---|
| Java (JDK) | 25 | Eclipse Temurin recommended |
| Apache Maven | 3.9+ | Or use the included wrapper |
| Redis | 7.0+ | Standalone; sentinel/cluster supported with config change |
| Docker | 24+ | For Docker Compose option |
| Docker Compose | 2.20+ | |

---

## Project Structure

```
api-rate-limiter-gateway/
├── gateway-service/            # Spring Cloud Gateway + rate-limit filter
│   ├── src/
│   │   ├── main/java/com/nexus/gateway/
│   │   └── test/java/com/nexus/gateway/
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   └── scripts/rate_limit.lua
│   ├── Dockerfile
│   └── pom.xml
├── backend-service/            # Sample downstream service (auth/users/orders/data)
│   ├── src/main/java/com/nexus/backend/
│   ├── src/main/resources/application.yml
│   ├── Dockerfile
│   └── pom.xml
├── docker-compose.yml
├── .env.example
├── .gitignore
└── README.md
```

---

## Configuration

All rate-limit behaviour is controlled via `gateway-service/src/main/resources/application.yml` or environment variables.

### Rate Limit Settings

```yaml
rate-limit:
  default-limit: 100            # requests per window (default for unlisted routes)
  default-window-seconds: 60    # window duration in seconds
  key-strategy: USER_ID         # USER_ID | IP | API_KEY

  routes:
    auth-route:
      limit: 10
      window-seconds: 60
    user-route:
      limit: 60
      window-seconds: 60
    order-route:
      limit: 30
      window-seconds: 60
    data-route:
      limit: 120
      window-seconds: 60
    public-route:
      limit: 200
      window-seconds: 60
```

### Key Strategy

| Strategy | Description | Header / Source |
|---|---|---|
| `USER_ID` | Extracts `sub` claim from a signed JWT. Falls back to IP if no/invalid token. | `Authorization: Bearer <token>` |
| `IP` | Uses the remote IP. Respects `X-Forwarded-For` for load-balanced deployments. | Remote address |
| `API_KEY` | Reads the raw API key header. Falls back to IP if absent. | `X-Api-Key: <key>` |

---

## Installation & Running

### Option A — Docker Compose (recommended)

This is the fastest path. All three services (Redis, backend, gateway) start with a single command.

**Step 1 — Clone the repository**

```bash
git clone https://github.com/cypher-me/api-rate-limiter-gateway.git
cd api-rate-limiter-gateway
```

**Step 2 — Create your environment file**

```bash
cp .env.example .env
# Edit .env and set JWT_SECRET to a random 32+ character string:
# openssl rand -base64 48
```

**Step 3 — Build and start**

```bash
docker compose up --build
```

Services will start in dependency order: Redis → Backend → Gateway. Wait until you see:

```
nexus-gateway  | Started GatewayApplication in X.XXX seconds
```

**Step 4 — Verify**

```bash
curl http://localhost:8080/api/public/health
```

Expected response:

```json
{
  "timestamp": "2025-05-01T12:00:00Z",
  "status": 200,
  "message": "Service is healthy",
  "data": { "status": "UP", ... }
}
```

**Stop all services**

```bash
docker compose down          # stop containers, keep volumes
docker compose down -v       # stop containers and delete Redis data
```

---

### Option B — Local (bare metal)

**Prerequisites:** Java 25, Maven 3.9+, Redis 7 running on `localhost:6379`.

**Step 1 — Start Redis**

```bash
# macOS (Homebrew)
brew services start redis

# Ubuntu / Debian
sudo systemctl start redis-server

# Docker (Redis only)
docker run -d -p 6379:6379 redis:7.2-alpine
```

**Step 2 — Build all modules**

```bash
cd api-rate-limiter-gateway
mvn clean package -DskipTests
```

**Step 3 — Start the backend service**

```bash
cd backend-service
mvn spring-boot:run
# Listening on http://localhost:8081
```

**Step 4 — Start the gateway (new terminal)**

```bash
cd gateway-service
JWT_SECRET="change-me-in-production-must-be-32-chars" \
mvn spring-boot:run
# Listening on http://localhost:8080
```

---

## Rate Limiting Behaviour

### How the counter works

Each client+route combination maps to a Redis key: `rl:{routeId}:{clientId}`.

On every request the atomic Lua script:
1. Increments the counter (`INCR`).
2. Sets expiry on the first increment (`EXPIRE`), starting the window.
3. Returns `[allowed, remaining, ttlSeconds]`.

The key expires automatically when the window ends, resetting the counter.

### Fail-open policy

If Redis is unreachable, the gateway **allows** the request and logs a warning. This prevents a Redis outage from cascading into a full gateway outage. To switch to fail-closed, modify `RateLimiterService.evaluate()` to return `RateLimitResult.denied(...)` in the `onErrorResume` handler.

### Per-route limits

| Route ID | Path Pattern | Limit | Window |
|---|---|---|---|
| `auth-route` | `/api/auth/**` | 10 req | 60 s |
| `user-route` | `/api/users/**` | 60 req | 60 s |
| `order-route` | `/api/orders/**` | 30 req | 60 s |
| `data-route` | `/api/data/**` | 120 req | 60 s |
| `public-route` | `/api/public/**` | 200 req | 60 s |

---

## API Reference

All endpoints are reached through the gateway on port **8080**.

---

### Gateway Management API

These endpoints expose operational controls for the gateway itself. In production, restrict access by network policy or an additional auth filter.

---

#### `GET /gateway/config`

Returns the currently active rate-limit configuration.

**Response `200 OK`**

```json
{
  "keyStrategy": "USER_ID",
  "defaultLimit": 100,
  "defaultWindowSeconds": 60,
  "routeOverrides": {
    "auth-route": { "limit": 10, "windowSeconds": 60 },
    "order-route": { "limit": 30, "windowSeconds": 60 }
  }
}
```

---

#### `GET /gateway/status/{key}`

Returns the current counter value and TTL for a specific Redis key.

**Path parameter**

| Param | Type | Description |
|---|---|---|
| `key` | string | URL-encoded Redis key, e.g. `rl%3Aorder-route%3Auser%3Aalice` |

**Response `200 OK`**

```json
{
  "key": "rl:order-route:user:alice",
  "count": "23",
  "ttlSeconds": 37
}
```

**Response `404 Not Found`** — key does not exist (counter not yet created or already expired).

---

#### `DELETE /gateway/limits/{key}`

Resets the rate-limit counter for a specific client+route key.

**Path parameter**

| Param | Type | Description |
|---|---|---|
| `key` | string | URL-encoded Redis key |

**Response `200 OK`**

```json
{
  "message": "Key deleted successfully",
  "key": "rl:order-route:user:alice"
}
```

**Response `404 Not Found`** — key did not exist.

---

#### `DELETE /gateway/limits`

Flushes **all** rate-limit keys (`rl:*`). Use with caution — this resets every client across every route.

**Response `200 OK`**

```json
{
  "message": "All rate-limit keys cleared",
  "deleted": 14
}
```

---

### Proxied Backend Routes

The following routes are proxied through the gateway to the backend service. Rate-limit headers are present on every response.

---

#### Authentication — `/api/auth/**`

Rate limit: **10 requests / 60 s** per client.

---

##### `POST /api/auth/login`

Authenticates a user and returns a bearer token.

**Request body**

```json
{
  "username": "alice",
  "password": "secret"
}
```

**Response `200 OK`**

```json
{
  "timestamp": "2025-05-01T12:00:00Z",
  "status": 200,
  "message": "Login successful",
  "data": {
    "token": "eyJhbGciOiJIUzI1NiJ9...",
    "expiresIn": 3600,
    "tokenType": "Bearer",
    "username": "alice"
  }
}
```

---

##### `POST /api/auth/refresh`

Refreshes an existing bearer token.

**Request body**

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9..."
}
```

**Response `200 OK`** — same structure as `/login`.

---

##### `POST /api/auth/logout`

Invalidates the current session (stateless acknowledgement).

**Response `200 OK`**

```json
{
  "timestamp": "...",
  "status": 200,
  "message": "Logged out successfully",
  "data": null
}
```

---

#### Users — `/api/users/**`

Rate limit: **60 requests / 60 s** per client.

---

##### `GET /api/users`

Returns all users.

**Response `200 OK`**

```json
{
  "timestamp": "...",
  "status": 200,
  "message": "Users retrieved",
  "data": [
    { "id": "u-001", "username": "alice", "email": "alice@example.com", "role": "ADMIN" },
    { "id": "u-002", "username": "bob",   "email": "bob@example.com",   "role": "USER"  }
  ]
}
```

---

##### `GET /api/users/{id}`

Returns a single user by ID.

**Path parameter**

| Param | Type | Description |
|---|---|---|
| `id` | string | User ID (e.g. `u-001`) |

**Response `200 OK`** — single user object.  
**Response `404 Not Found`** — user does not exist.

---

##### `POST /api/users`

Creates a new user.

**Request body**

```json
{
  "username": "dave",
  "email": "dave@example.com"
}
```

**Response `201 Created`**

```json
{
  "timestamp": "...",
  "status": 201,
  "message": "User created",
  "data": { "id": "u-a1b2c3d4", "username": "dave", "email": "dave@example.com", "role": "USER" }
}
```

---

##### `DELETE /api/users/{id}`

Deletes a user by ID.

**Response `200 OK`** — deletion confirmed.  
**Response `404 Not Found`** — user does not exist.

---

#### Orders — `/api/orders/**`

Rate limit: **30 requests / 60 s** per client.

---

##### `GET /api/orders`

Returns all orders.

**Response `200 OK`**

```json
{
  "timestamp": "...",
  "status": 200,
  "message": "Orders retrieved",
  "data": [
    {
      "id": "ord-001", "userId": "u-001", "item": "Laptop",
      "amount": 1299.99, "status": "SHIPPED", "createdAt": "2025-04-01T09:00:00Z"
    }
  ]
}
```

---

##### `GET /api/orders/{id}`

Returns a single order.

**Response `200 OK`** — single order object.  
**Response `404 Not Found`** — order does not exist.

---

##### `POST /api/orders`

Creates a new order.

**Request body**

```json
{
  "userId": "u-001",
  "item": "Keyboard",
  "amount": 149.99
}
```

**Response `201 Created`**

```json
{
  "timestamp": "...",
  "status": 201,
  "message": "Order created",
  "data": {
    "id": "ord-x1y2z3w4", "userId": "u-001", "item": "Keyboard",
    "amount": 149.99, "status": "PENDING", "createdAt": "..."
  }
}
```

---

##### `PATCH /api/orders/{id}/status`

Updates the status of an existing order.

**Request body**

```json
{ "status": "SHIPPED" }
```

**Response `200 OK`** — updated order object.  
**Response `404 Not Found`** — order does not exist.

---

#### Data / Analytics — `/api/data/**`

Rate limit: **120 requests / 60 s** per client.

---

##### `GET /api/data/summary`

Returns a high-level business summary.

**Response `200 OK`**

```json
{
  "timestamp": "...",
  "status": 200,
  "message": "Summary retrieved",
  "data": {
    "totalUsers": 3,
    "totalOrders": 3,
    "totalRevenue": 1888.98,
    "pendingOrders": 1,
    "shippedOrders": 1,
    "deliveredOrders": 1
  }
}
```

---

##### `GET /api/data/metrics`

Returns monthly order and revenue metrics.

**Response `200 OK`**

```json
{
  "timestamp": "...",
  "status": 200,
  "message": "Metrics retrieved",
  "data": [
    { "month": "2025-03", "orders": 45, "revenue": 12450.00 },
    { "month": "2025-04", "orders": 62, "revenue": 18900.50 },
    { "month": "2025-05", "orders": 38, "revenue":  9200.00 }
  ]
}
```

---

#### Public (Unauthenticated) — `/api/public/**`

Rate limit: **200 requests / 60 s** per client. No authentication required.

---

##### `GET /api/public/health`

Returns service health status.

**Response `200 OK`**

```json
{
  "timestamp": "...",
  "status": 200,
  "message": "Service is healthy",
  "data": { "status": "UP", "service": "nexus-backend", "timestamp": "..." }
}
```

---

##### `GET /api/public/info`

Returns service metadata.

**Response `200 OK`**

```json
{
  "timestamp": "...",
  "status": 200,
  "message": "Service info",
  "data": {
    "name": "Nexus Backend Service",
    "version": "1.0.0",
    "docs": "https://docs.nexus.internal/api"
  }
}
```

---

## Response Headers

Every response that passes through the gateway includes these headers:

| Header | Description | Example |
|---|---|---|
| `X-RateLimit-Limit` | Maximum requests allowed per window | `100` |
| `X-RateLimit-Remaining` | Requests remaining in the current window | `73` |
| `X-RateLimit-Reset` | Seconds until the window resets | `42` |
| `Retry-After` | Only on `429` — seconds before retry is safe | `42` |

---

## Error Responses

All gateway-level errors follow a consistent JSON envelope:

```json
{
  "timestamp": "2025-05-01T12:00:42.000Z",
  "status":    429,
  "error":     "Too Many Requests",
  "message":   "Rate limit exceeded. Retry after 42 seconds.",
  "path":      "/api/orders",
  "retryAfter": 42
}
```

| HTTP Status | Condition |
|---|---|
| `429 Too Many Requests` | Client has exceeded the configured rate limit |
| `502 Bad Gateway` | Upstream service connection refused or returned an error |
| `503 Service Unavailable` | Upstream service temporarily unreachable |
| `500 Internal Server Error` | Unhandled gateway pipeline exception |

---

## Environment Variables

| Variable | Default | Description |
|---|---|---|
| `REDIS_HOST` | `localhost` | Redis hostname or IP |
| `REDIS_PORT` | `6379` | Redis port |
| `REDIS_PASSWORD` | *(empty)* | Redis AUTH password (leave blank if none) |
| `BACKEND_URI` | `http://localhost:8081` | Base URI for the downstream backend |
| `JWT_SECRET` | *(insecure default)* | HMAC-SHA key for JWT verification — **must be changed** |

Generate a secure `JWT_SECRET`:

```bash
openssl rand -base64 48
```

---

## Testing

**Run all unit tests**

```bash
cd gateway-service
mvn test
```

**Test rate limiting manually**

The following shell loop sends 15 requests to an endpoint with a limit of 10:

```bash
for i in $(seq 1 15); do
  STATUS=$(curl -s -o /dev/null -w "%{http_code}" http://localhost:8080/api/auth/login \
    -X POST -H "Content-Type: application/json" \
    -d '{"username":"test","password":"test"}')
  echo "Request $i: HTTP $STATUS"
done
```

Requests 1–10 return `200`. Requests 11–15 return `429`.

**Inspect a rate-limit key in Redis**

```bash
# Connect to the Redis CLI inside Docker
docker exec -it nexus-redis redis-cli

# List all rate-limit keys
KEYS rl:*

# Inspect a specific key
GET rl:auth-route:ip:172.18.0.1
TTL rl:auth-route:ip:172.18.0.1
```

---

## Observability

### Health check

```
GET http://localhost:8080/actuator/health
```

### Prometheus metrics

```
GET http://localhost:8080/actuator/prometheus
```

Notable metrics exposed:

- `spring_cloud_gateway_requests_seconds` — request latency per route and status
- `jvm_memory_used_bytes` — JVM heap usage
- `lettuce_command_completion_*` — Redis command latency

### Gateway route info

```
GET http://localhost:8080/actuator/gateway/routes
```

Returns the full resolved route table with predicates and filter chains.

---

## License

MIT

<!-- v1.0.0 release -->
<!-- api-ref -->
<!-- backend-ref -->
<!-- headers-table -->
<!-- observability -->
<!-- testing-section -->
<!-- install -->
<!-- mgmt-api -->
<!-- backend-routes -->
<!-- headers-table -->
<!-- observability -->
<!-- testing -->
