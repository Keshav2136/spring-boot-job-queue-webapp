# Job Queue API (Spring Boot)

In-memory priority job queue with retries, exponential backoff and a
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
Single-instance and in-memory: jobs vanish on restart and there is no
background worker thread, processing is pull-based via `process-next` so the
behaviour is deterministic to demo and test. For production, persist jobs
(PostgreSQL with `SELECT ... FOR UPDATE SKIP LOCKED`, or Redis/SQS) and run
scheduled workers that claim due jobs.
