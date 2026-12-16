package com.keshav.jobqueue;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Priority job queue with retries. In Spring, backed by JPA (in-memory
 * H2 by default, real PostgreSQL/Supabase under the `postgres` profile,
 * so queued/failed jobs survive restarts); the no-arg constructor keeps
 * a plain in-memory map for unit tests. Claiming is synchronized in
 * this process (single instance, pull-based); multi-instance workers
 * should claim rows with SELECT ... FOR UPDATE SKIP LOCKED.
 */
@Service
public class JobQueueService {
    public enum Status { QUEUED, SUCCEEDED, FAILED, DEAD, CANCELLED }

    public record Job(long id, String type, String payload, int priority, Status status,
                      int attempts, int maxAttempts, String result, String lastError,
                      Instant createdAt, Instant updatedAt, Instant nextRetryAt) {}

    private static final class MutableJob {
        long id; String type; String payload; int priority; Status status = Status.QUEUED;
        int attempts; int maxAttempts; String result; String lastError;
        Instant createdAt; Instant updatedAt; Instant nextRetryAt;
        Job snapshot() { return new Job(id, type, payload, priority, status, attempts, maxAttempts,
            result, lastError, createdAt, updatedAt, nextRetryAt); }
    }

    private final JobRepository repository; // null in unit-test mode
    private final Map<Long, MutableJob> jobs = new LinkedHashMap<>();
    private final AtomicLong sequence = new AtomicLong(0);

    public JobQueueService() { this.repository = null; }

    @Autowired
    public JobQueueService(JobRepository repository) { this.repository = repository; }

    @Transactional
    public synchronized Job enqueue(String type, String payload, int priority, int maxAttempts) {
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts must be at least 1");
        String cleanPayload = payload == null ? "" : payload;
        if (repository != null) {
            return repository.save(new JobEntity(type, cleanPayload, priority, maxAttempts,
                    Instant.now())).toRecord();
        }
        MutableJob job = new MutableJob();
        job.id = sequence.incrementAndGet();
        job.type = type; job.payload = cleanPayload;
        job.priority = priority; job.maxAttempts = maxAttempts;
        job.createdAt = Instant.now(); job.updatedAt = job.createdAt;
        jobs.put(job.id, job);
        return job.snapshot();
    }

    /** Runs the highest-priority due job (FIFO within a priority). Built-in handlers:
        "echo" succeeds with the payload, "uppercase" succeeds upper-cased,
        "fail" always fails so retries and dead-lettering can be exercised. */
    @Transactional
    public synchronized Optional<Job> processNext() { return processNextAt(Instant.now()); }

    synchronized Optional<Job> processNextAt(Instant now) {
        if (repository != null) {
            JobEntity next = repository.findAll().stream()
                .filter(j -> j.status == Status.QUEUED || j.status == Status.FAILED)
                .filter(j -> j.nextRetryAt == null || !j.nextRetryAt.isAfter(now))
                .min(Comparator.comparingInt((JobEntity j) -> -j.priority)
                        .thenComparingLong(j -> j.id))
                .orElse(null);
            if (next == null) return Optional.empty();
            next.attempts++; next.updatedAt = now;
            try {
                next.result = runHandler(next.type, next.payload);
                next.status = Status.SUCCEEDED; next.lastError = null; next.nextRetryAt = null;
            } catch (RuntimeException ex) {
                next.lastError = ex.getMessage();
                if (next.attempts >= next.maxAttempts) {
                    next.status = Status.DEAD; next.nextRetryAt = null;
                } else {
                    next.status = Status.FAILED;
                    next.nextRetryAt = now.plusSeconds(backoffSeconds(next.attempts));
                }
            }
            return Optional.of(repository.save(next).toRecord());
        }
        MutableJob next = jobs.values().stream()
            .filter(j -> j.status == Status.QUEUED || j.status == Status.FAILED)
            .filter(j -> j.nextRetryAt == null || !j.nextRetryAt.isAfter(now))
            .min(Comparator.comparingInt((MutableJob j) -> -j.priority).thenComparingLong(j -> j.id))
            .orElse(null);
        if (next == null) return Optional.empty();
        next.attempts++; next.updatedAt = now;
        try {
            next.result = runHandler(next.type, next.payload);
            next.status = Status.SUCCEEDED; next.lastError = null; next.nextRetryAt = null;
        } catch (RuntimeException ex) {
            next.lastError = ex.getMessage();
            if (next.attempts >= next.maxAttempts) {
                next.status = Status.DEAD; next.nextRetryAt = null;
            } else {
                next.status = Status.FAILED;
                next.nextRetryAt = now.plusSeconds(backoffSeconds(next.attempts));
            }
        }
        return Optional.of(next.snapshot());
    }

    private static String runHandler(String type, String payload) {
        return switch (type) {
            case "echo" -> payload;
            case "uppercase" -> payload.toUpperCase(Locale.ROOT);
            case "fail" -> throw new IllegalStateException("simulated failure");
            default -> throw new IllegalArgumentException("unknown job type: " + type);
        };
    }

    private static long backoffSeconds(int attempts) {
        return 1L << Math.min(attempts, 6); // 2s, 4s, 8s, ...
    }

    public synchronized Optional<Job> get(long id) {
        if (repository != null) return repository.findById(id).map(JobEntity::toRecord);
        MutableJob job = jobs.get(id);
        return job == null ? Optional.empty() : Optional.of(job.snapshot());
    }

    public synchronized List<Job> list(Status status) {
        List<Job> all = repository != null
                ? repository.findAll().stream().map(JobEntity::toRecord)
                        .sorted(Comparator.comparingLong(Job::id)).toList()
                : jobs.values().stream().map(MutableJob::snapshot).toList();
        return all.stream().filter(j -> status == null || j.status() == status).toList();
    }

    @Transactional
    public synchronized Optional<Job> cancel(long id) {
        if (repository != null) {
            return repository.findById(id).map(e -> {
                if (e.status == Status.QUEUED || e.status == Status.FAILED) {
                    e.status = Status.CANCELLED; e.nextRetryAt = null; e.updatedAt = Instant.now();
                    repository.save(e);
                }
                return e.toRecord();
            });
        }
        MutableJob job = jobs.get(id);
        if (job == null) return Optional.empty();
        if (job.status == Status.QUEUED || job.status == Status.FAILED) {
            job.status = Status.CANCELLED; job.nextRetryAt = null; job.updatedAt = Instant.now();
        }
        return Optional.of(job.snapshot());
    }

    public synchronized Map<String, Long> stats() {
        Map<String, Long> stats = new LinkedHashMap<>();
        for (Status status : Status.values()) stats.put(status.name(), 0L);
        if (repository != null) {
            repository.findAll().forEach(j -> stats.merge(j.status.name(), 1L, Long::sum));
        } else {
            jobs.values().forEach(j -> stats.merge(j.status.name(), 1L, Long::sum));
        }
        return stats;
    }
}
