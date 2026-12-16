package com.keshav.jobqueue;
import jakarta.persistence.*;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;

/** JPA row for a job. Default profile: in-memory H2. Postgres profile:
 *  PostgreSQL/Supabase, so queued/failed jobs survive restarts. Claiming
 *  is still synchronized in-process (single instance); multi-instance
 *  workers should claim with SELECT ... FOR UPDATE SKIP LOCKED. */
@Entity
@Table(name = "jobs")
class JobEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false, length = 128)
    public String type;
    @Column(length = 4000)
    public String payload;
    public int priority;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16)
    public JobQueueService.Status status = JobQueueService.Status.QUEUED;
    public int attempts;
    public int maxAttempts;
    @Column(length = 4000)
    public String result;
    @Column(length = 2000)
    public String lastError;
    @Column(nullable = false)
    public Instant createdAt;
    @Column(nullable = false)
    public Instant updatedAt;
    public Instant nextRetryAt;

    protected JobEntity() {}
    JobEntity(String type, String payload, int priority, int maxAttempts, Instant now) {
        this.type = type; this.payload = payload; this.priority = priority;
        this.maxAttempts = maxAttempts; this.createdAt = now; this.updatedAt = now;
    }
    JobQueueService.Job toRecord() {
        return new JobQueueService.Job(id, type, payload, priority, status, attempts,
                maxAttempts, result, lastError, createdAt, updatedAt, nextRetryAt);
    }
}

interface JobRepository extends JpaRepository<JobEntity, Long> {}
