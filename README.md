
# HoldIt





[![CI](https://github.com/eetoorivarshika06/holdit/actions/workflows/ci.yml/badge.svg)](https://github.com/eetoorivarshika06/holdit/actions/workflows/ci.yml)

HoldIt is a small inventory reservation service for flash sales. When many
people try to buy the last units at once, a basic “check stock, then reserve”
flow can let more orders through than there are items. HoldIt makes that race
visible and compares strategies that prevent it.

## Architecture

```mermaid
flowchart LR
    Browser[Browser] --> UI[React + Vite dashboard]
    UI -->|REST /api| API[Spring Boot API]
    API --> Strategies[Reservation strategies]
    API --> Worker[Scheduled hold expiry]
    API --> Invariants[Invariant checker]
    API --> DB[(PostgreSQL 16)]
    Migrations[Flyway migrations] --> DB
    Bench[Benchmark runner] --> DB
```

The dashboard is a React single-page app served by Nginx in Docker. The API
stores inventory, holds, orders, and the stock-event diary in PostgreSQL.

> **Screenshot placeholder:** Add the inventory dashboard screenshot here.
>
> **Screenshot placeholder:** Add the item detail and simulation screenshots here.

## Reservation strategies

The API can select a strategy with `HOLDIT_RESERVATION_STRATEGY` (default:
`PESSIMISTIC_LOCK`). Simulations can choose a strategy per request.

| Strategy | Safety approach | Trade-off |
|---|---|---|
| `NAIVE` | Reads availability, then writes a hold without coordinating concurrent requests. | Fast in some runs, but it can oversell. Kept to demonstrate the race. |
| `PESSIMISTIC_LOCK` | Locks the item row while checking stock and creating a hold. | Prevents overselling for an item, but requests for the same item wait in line. |
| `OPTIMISTIC_VERSION` | Uses an item version and retries conflicts a bounded number of times. | Allows concurrent attempts, but retries can be expensive and eventually give up under heavy contention. |

Available stock is calculated from total stock minus ACTIVE and CONFIRMED hold
quantities. It is not stored separately.

## Results
**Key findings**
- The naive strategy oversold 18 units at 200 threads and 31 at 500 threads (100 in stock, median of 5 runs). The invariant checker caught every case.
- Row-level locking removed all oversells. On one hot item it cost roughly 85% of throughput, but with load spread over 20 items it matched naive (549 vs 511 requests/s).
- My optimistic-versioning implementation performed worst: every hold bumps the item's version, so concurrent holds conflict and some buyers gave up after 20 retries.

Measured on **2026-12-18**, using **Java 21.0.13.1**, **PostgreSQL 16 via
Testcontainers**, and a **50-connection pool**. The machine was an **AMD Ryzen 7
7730U with Radeon Graphics**, 16 logical processors, and 13.84 GB RAM. Each row
reports the median of five measured runs after one discarded warm-up run.

| Strategy | Scenario | Threads | Requests/s | p50 ms | p95 ms | p99 ms | Successful holds | Sold-out rejections | Optimistic gave up | Errors | Oversold | Invariant |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| NAIVE | A: hot item, stock 100 | 50 | 388.20 | 97.57 | 116.58 | 121.11 | 50 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | A: hot item, stock 100 | 200 | 578.17 | 246.38 | 310.49 | 313.86 | 118 | 82 | 0 | 0 | 18 | FAIL (0/5) |
| NAIVE | A: hot item, stock 100 | 500 | 722.55 | 344.42 | 540.65 | 589.30 | 131 | 369 | 0 | 0 | 31 | FAIL (0/5) |
| NAIVE | A: hot item, stock 1000 | 50 | 574.22 | 76.54 | 83.83 | 85.07 | 50 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | A: hot item, stock 1000 | 200 | 538.49 | 176.66 | 321.98 | 326.87 | 200 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | A: hot item, stock 1000 | 500 | 504.70 | 513.89 | 838.67 | 866.97 | 500 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | B: spread, 20 items x 50 | 500 | 511.01 | 448.63 | 874.16 | 889.02 | 500 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 100 | 50 | 58.11 | 440.00 | 822.48 | 853.32 | 50 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 100 | 200 | 82.86 | 1441.86 | 2294.30 | 2376.07 | 100 | 100 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 100 | 500 | 94.29 | 2832.02 | 5028.40 | 5231.15 | 100 | 400 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 1000 | 50 | 69.03 | 358.75 | 679.83 | 711.81 | 50 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 1000 | 200 | 69.33 | 1427.80 | 2715.52 | 2837.32 | 200 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 1000 | 500 | 67.55 | 3762.51 | 7011.24 | 7309.60 | 500 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | B: spread, 20 items x 50 | 500 | 548.90 | 410.97 | 717.53 | 809.22 | 500 | 0 | 0 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 100 | 50 | 27.61 | 1471.51 | 1756.42 | 1810.68 | 35 | 0 | 15 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 100 | 200 | 27.59 | 6716.20 | 7128.26 | 7187.14 | 98 | 0 | 102 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 100 | 500 | 56.78 | 8530.29 | 8762.86 | 8775.95 | 100 | 400 | 0 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 1000 | 50 | 42.85 | 870.44 | 1152.33 | 1165.34 | 37 | 0 | 13 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 1000 | 200 | 24.46 | 7454.21 | 8085.64 | 8151.19 | 101 | 0 | 99 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 1000 | 500 | 25.31 | 17868.88 | 19549.91 | 19636.61 | 248 | 0 | 252 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | B: spread, 20 items x 50 | 500 | 279.07 | 825.62 | 1621.51 | 1702.49 | 500 | 0 | 0 | 0 | 0 | PASS |

These are relative measurements from a laptop, not production capacity
estimates. Results vary with hardware, machine load, database timing, and
scheduling. Full methodology and generated results are in
[`docs/benchmark.md`](docs/benchmark.md).

## Invariant checker

`GET /api/items/{id}/invariant` checks persisted data directly. It verifies
that active plus confirmed holds do not exceed stock; stock-event totals match
hold totals for created, confirmed, and expired holds; and orders correspond
only to confirmed holds, with exactly one order per confirmed hold. Past-due
ACTIVE holds are reported as warnings until the expiry worker processes them.
`GET /api/invariants` checks all items and summarizes the outcome.

## Run with Docker

Docker Compose starts PostgreSQL, the API, and the dashboard. The existing
PostgreSQL defaults (database/user `holdit`, port `5432`, named volume
`postgres_data`) are preserved.

```powershell
docker compose up --build
```

Open the dashboard at <http://localhost:5173> and the API at
<http://localhost:8080>. Compose uses safe local-only defaults; optionally copy
`.env.example` to `.env` to customize ports, strategy, expiry, CORS, or the
frontend API URL. Change `VITE_API_URL` to a browser-reachable backend URL when
building for a different host. To stop the services while retaining database
data, run `docker compose down`.

The Docker profile disables simulations by default to avoid exposing a
resource-intensive load-generation endpoint in a deployed container. Set
`HOLDIT_SIMULATION_ENABLED=true` in `.env` only when you intentionally want to
enable it.

## Run without Docker

Start PostgreSQL 16 with the values from `.env.example`, then run the backend:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Run the frontend in a separate terminal:

```powershell
cd frontend
npm install
npm run dev
```

Set `VITE_API_URL` if the backend is not at `http://localhost:8080`. The
frontend defaults to the Vite development server at
<http://localhost:5173>.

## API overview

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/items` | List items and calculated stock/hold/order totals. |
| `POST` | `/api/items` | Create an item with its total stock. |
| `GET` | `/api/items/{id}` | Read item stock and hold totals. |
| `GET` | `/api/items/{id}/holds?status=ACTIVE` | List the latest holds, optionally filtered by status. |
| `POST` | `/api/items/{id}/holds` | Create an idempotent time-limited hold. |
| `POST` | `/api/holds/{holdId}/confirm` | Confirm a hold using the `Idempotency-Key` header. |
| `GET` | `/api/items/{id}/invariant` | Check one item's persisted invariants. |
| `GET` | `/api/invariants` | Check all items. |
| `POST` | `/api/simulations` | Run a bounded concurrency simulation; disabled in the Docker profile by default. |
| `GET` | `/api/benchmark/results` | Read the latest benchmark JSON, or an empty list if absent. |

## Testing

Backend tests use Testcontainers with throwaway PostgreSQL databases:

```powershell
cd backend
.\mvnw.cmd test
```

Frontend lint and production build:

```powershell
cd frontend
npm ci
npm run lint
npm run build
```

The benchmark is intentionally separate from CI and takes several minutes:

```powershell
cd backend
.\mvnw.cmd test -Pbenchmark
```

## Known limitations and next steps

- The database is a single PostgreSQL instance; high availability and failover
  are not configured.
- The naive strategy is intentionally unsafe and can oversell.
- There is no authentication or authorization; do not expose the API publicly
  without adding it.
- The benchmark is a laptop comparison, not a production load test.
- The simulation history is kept only in the current browser session.
- For a larger deployment, I would evaluate Redis or another shared
  coordination layer, multi-instance load tests, database failover, and
  multi-region consistency before making availability or latency guarantees.
