# HoldIt

HoldIt is a flash-sale inventory reservation engine. It will compare approaches
for safely reserving limited stock under concurrent requests.

## Stage 0: Setup

Implemented:

- Java 21 and Spring Boot 3 backend in `backend/`, built with the Maven Wrapper.
- PostgreSQL 16 for local development through Docker Compose.
- Spring Boot health endpoint at `http://localhost:8080/actuator/health`.
- Local database settings can be overridden with environment variables or a
  root `.env` file. Copy `.env.example` to `.env` to customize them. The
  checked-in Compose defaults are for local development only.

### Run PostgreSQL

From the repository root:

```powershell
Copy-Item .env.example .env
docker compose up -d postgres
```

The `.env` copy is optional when using the local defaults. PostgreSQL is
available on port `5432` by default.

### Run the backend

In another terminal:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Check the health endpoint:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

### Run backend tests

From `backend/`:

```powershell
.\mvnw.cmd test
```

## Stage 6: Hold expiry

Active holds are checked every 5 seconds by default. Change
`holdit.expiry.interval-ms` to adjust the interval, or set
`holdit.expiry.enabled=false` to turn off scheduled runs; the worker remains
available to tests and other application code.

To see an existing active hold expire in the local PostgreSQL container, mark
the newest active hold as expired by time, then inspect its status and diary:

```powershell
docker compose exec -T postgres psql -U holdit -d holdit -c "UPDATE holds SET expires_at = NOW() - INTERVAL '1 second' WHERE id = (SELECT id FROM holds WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1);"
Start-Sleep -Seconds 6
docker compose exec -T postgres psql -U holdit -d holdit -c "SELECT id, status, expires_at FROM holds ORDER BY id DESC LIMIT 5;"
docker compose exec -T postgres psql -U holdit -d holdit -c "SELECT item_id, type, qty, created_at FROM stock_events ORDER BY id DESC LIMIT 5;"
```

## Stage 7: Invariant checks

Check one item's stock and event/order consistency:

```powershell
Invoke-RestMethod http://localhost:8080/api/items/1/invariant
```

Check all items and receive an overall summary:

```powershell
Invoke-RestMethod http://localhost:8080/api/invariants
```

The item response reports rule violations separately from warnings. Past-due
ACTIVE holds are warnings; they do not make `ok` false until the expiry worker
processes them.

## Stage 8: Strategy benchmark

From `backend/`, run the separate benchmark profile. It uses a throwaway
PostgreSQL 16 Testcontainer and writes measured results to `docs/benchmark.md`.

```powershell
.\mvnw.cmd test -Pbenchmark
```

## Stage progress

- [x] Stage 0 - Setup
- [x] Stage 1 - Schema
- [x] Stage 2 - Naive hold
- [x] Stage 3 - Prove the bug
- [x] Stage 4 - Strategy interface
- [x] Stage 5 - Confirm purchase
- [x] Stage 6 - Expiry worker
- [x] Stage 7 - Invariant checker
- [x] Stage 8 - Benchmark
- [ ] Stage 9 - Dashboard
- [ ] Stage 10 - Ship
