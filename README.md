# Job Queue (Web + API)

Priority job queue with retries, exponential backoff and a
dead-letter state. Jobs run highest-priority first, FIFO within a priority.
A worker pulls work with `POST /api/jobs/process-next`; failed jobs become
due again after 2s, 4s, 8s, ... and move to `DEAD` once attempts run out.

Built-in handlers (swap in real ones in `JobQueueService`):
- `echo` - succeeds, result is the payload
- `uppercase` - succeeds, result is the payload upper-cased
- `fail` - always fails, to exercise retries / dead-lettering
- anything else - fails as an unknown job type

## Run
Requires Java 21 and Maven.

```bash
mvn spring-boot:run
# listens on http://localhost:8087
```

## Web UI
Thymeleaf dashboard at `GET /`: per-status counts, enqueue form
(type/payload/priority/max attempts), "process next due job" button,
status filter, job table with result/error and cancel buttons. It
uses the same `JobQueueService` as the REST API; there is
still no background worker, processing is pull-based. Run
`mvn spring-boot:run`, then open http://localhost:8087/ in a
browser. Like the API, the web UI has no auth by default; jobs live in
in-memory H2 unless the Postgres profile is on (see below).

## Endpoints
| Method | Path | Description |
| --- | --- | --- |
| GET | `/healthz` | Health check and queue stats |
| POST | `/api/jobs` | Enqueue a job (`type`, `payload`, `priority`, `maxAttempts`) |
| GET | `/api/jobs?status=QUEUED` | List jobs, optionally filtered |
| GET | `/api/jobs/{id}` | One job |
| POST | `/api/jobs/process-next` | Run the next due job |
| POST | `/api/jobs/{id}/cancel` | Cancel a queued/failed job |
| GET | `/api/jobs/stats` | Counts per status |

```bash
curl -X POST localhost:8087/api/jobs -H 'Content-Type: application/json' \
  -d '{"type":"uppercase","payload":"hello","priority":5}'
curl -X POST localhost:8087/api/jobs/process-next
```

Job lifecycle: `QUEUED -> SUCCEEDED`, or `QUEUED -> FAILED -> (retry) ->
SUCCEEDED / DEAD`, plus `CANCELLED` from queued/failed.

## Tests
```bash
mvn test
```

## Notes / limits
Single-instance and pull-based: there is no background worker thread,
processing is via `process-next` so behaviour is deterministic to demo
and test, and job claiming is synchronized in-process. Jobs persist
under the Postgres profile (below); default H2 jobs vanish on restart.
For production, run scheduled workers that claim due jobs with
`SELECT ... FOR UPDATE SKIP LOCKED` (or use Redis/SQS), and replace
Hibernate `ddl-auto=update` with migrations.

## PostgreSQL / Supabase (optional)

Default run and `mvn test` need no database server: JPA uses in-memory
H2 (`jdbc:h2:mem:job_queue`), so jobs, attempts and retry schedule vanish on restart. For persistence,
activate the `postgres` profile (`application-postgres.properties`),
which reads `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` /
`SPRING_DATASOURCE_PASSWORD` from the environment. Schema is created/
updated by Hibernate (`JPA_DDL_AUTO=update` by default); use Flyway or
Liquibase migrations before calling this production.

Local Postgres via Docker:

```sh
docker compose up -d postgres          # postgres:16 on localhost:15436
SPRING_PROFILES_ACTIVE=postgres \
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:15436/job_queue \
SPRING_DATASOURCE_USERNAME=app SPRING_DATASOURCE_PASSWORD=app \
  mvn spring-boot:run                  # http://localhost:8087
```

(`app`/`app` are throwaway local-dev credentials from
`docker-compose.yml`, overridable via `POSTGRES_USER`/`POSTGRES_PASSWORD`;
see `.env.example`. Spring Boot does not load `.env` files by itself,
so export the variables or set them on your host.)

Supabase is just hosted PostgreSQL, so the same profile works; only
the connection string changes. Supabase dashboards hand out a
`DATABASE_URL` like
`postgresql://postgres.<project-ref>:<password>@aws-0-<region>.pooler.supabase.com:6543/postgres`.
This app does not parse `DATABASE_URL` directly: convert it to JDBC by
moving credentials into the username/password variables:

```sh
SPRING_PROFILES_ACTIVE=postgres \
SPRING_DATASOURCE_URL='jdbc:postgresql://aws-0-<region>.pooler.supabase.com:6543/postgres?sslmode=require&prepareThreshold=0' \
SPRING_DATASOURCE_USERNAME='postgres.<project-ref>' \
SPRING_DATASOURCE_PASSWORD='<database password from the Supabase dashboard>' \
  mvn spring-boot:run
```

Pooler notes: port 6543 is PgBouncer in transaction mode, hence
`prepareThreshold=0` (server-side prepared statements do not survive
transaction pooling) and `sslmode=require`. For the first run / schema
changes, the session pooler or direct connection
(`db.<project-ref>.supabase.co:5432`, username `postgres`) is the
safer choice; direct connections may require IPv6 or Supabase's IPv4
add-on depending on plan. A direct database connection is a trusted
backend credential and bypasses Supabase Row Level Security, so keep
it server-side only, never in a frontend or in git, and rotate it if
it ever leaks.

Claiming is synchronized in-process, so run one instance. A
multi-instance worker should claim the next due job atomically, e.g.
`SELECT ... FROM jobs WHERE status IN ('QUEUED','FAILED')
AND (next_retry_at IS NULL OR next_retry_at <= now())
ORDER BY priority DESC, id ASC FOR UPDATE SKIP LOCKED LIMIT 1`,
inside the transaction that marks it running.

## Optional API-key auth / JWT

Auth is off by default. Set `API_KEY` in the environment and every
`/api/**` request must then send header `X-API-Key: <value>`
(constant-time comparison in `ApiKeyAuthFilter`; missing/wrong key
gets `401`). Unset/blank `API_KEY` disables the check, which is how
local runs and tests work with no secret in the repo. Scope is honest:
`/healthz`, the Thymeleaf dashboard and any public redirect routes are
not covered (a browser cannot attach the header), so do not expose
the dashboard publicly without real auth in front of it.

JWT is not implemented here; an API key identifies a caller, not a
user. To add user auth, add
`spring-boot-starter-oauth2-resource-server`, set
`spring.security.oauth2.resourceserver.jwt.issuer-uri` from the
environment (for Supabase Auth:
`https://<project-ref>.supabase.co/auth/v1`, which publishes JWKS for
signature validation), require a valid `Authorization: Bearer <jwt>`
on `/api/**`, and authorize on its claims (`sub`, `aud`, `exp`, role).
Never validate tokens with the Supabase `service_role` key in app
code, and never ship that key to a client.
