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

## Stage progress

- [x] Stage 0 - Setup
- [x] Stage 1 - Schema
- [x] Stage 2 - Naive hold
- [x] Stage 3 - Prove the bug
- [x] Stage 4 - Strategy interface
- [x] Stage 5 - Confirm purchase
- [ ] Stage 6 - Expiry worker
- [ ] Stage 7 - Invariant checker
- [ ] Stage 8 - Benchmark
- [ ] Stage 9 - Dashboard
- [ ] Stage 10 - Ship
