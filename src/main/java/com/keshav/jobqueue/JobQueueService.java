package com.keshav.jobqueue;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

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

    private final Map<Long, MutableJob> jobs = new LinkedHashMap<>();
    private final AtomicLong sequence = new AtomicLong(0);

    public synchronized Job enqueue(String type, String payload, int priority, int maxAttempts) {
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts must be at least 1");
        MutableJob job = new MutableJob();
        job.id = sequence.incrementAndGet();
        job.type = type; job.payload = payload == null ? "" : payload;
        job.priority = priority; job.maxAttempts = maxAttempts;
        job.createdAt = Instant.now(); job.updatedAt = job.createdAt;
        jobs.put(job.id, job);
        return job.snapshot();
    }

    /** Runs the highest-priority due job (FIFO within a priority). Built-in handlers:
        "echo" succeeds with the payload, "uppercase" succeeds upper-cased,
        "fail" always fails so retries and dead-lettering can be exercised. */
    public synchronized Optional<Job> processNext() { return processNextAt(Instant.now()); }

    synchronized Optional<Job> processNextAt(Instant now) {
        MutableJob next = jobs.values().stream()
            .filter(j -> j.status == Status.QUEUED || j.status == Status.FAILED)
            .filter(j -> j.nextRetryAt == null || !j.nextRetryAt.isAfter(now))
            .min(Comparator.comparingInt((MutableJob j) -> -j.priority).thenComparingLong(j -> j.id))
            .orElse(null);
        if (next == null) return Optional.empty();
        next.attempts++; next.updatedAt = now;
        try {
            next.result = switch (next.type) {
                case "echo" -> next.payload;
                case "uppercase" -> next.payload.toUpperCase(Locale.ROOT);
                case "fail" -> throw new IllegalStateException("simulated failure");
                default -> throw new IllegalArgumentException("unknown job type: " + next.type);
            };
            next.status = Status.SUCCEEDED; next.lastError = null; next.nextRetryAt = null;
        } catch (RuntimeException ex) {
            next.lastError = ex.getMessage();
            if (next.attempts >= next.maxAttempts) {
                next.status = Status.DEAD; next.nextRetryAt = null;
            } else {
                next.status = Status.FAILED;
                long backoffSeconds = 1L << Math.min(next.attempts, 6); // 2s, 4s, 8s, ...
                next.nextRetryAt = now.plusSeconds(backoffSeconds);
            }
        }
        return Optional.of(next.snapshot());
    }

    public synchronized Optional<Job> get(long id) {
        MutableJob job = jobs.get(id);
        return job == null ? Optional.empty() : Optional.of(job.snapshot());
    }

    public synchronized List<Job> list(Status status) {
        return jobs.values().stream()
            .filter(j -> status == null || j.status == status)
            .map(MutableJob::snapshot).toList();
    }

    public synchronized Optional<Job> cancel(long id) {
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
        jobs.values().forEach(j -> stats.merge(j.status.name(), 1L, Long::sum));
        return stats;
    }
}
