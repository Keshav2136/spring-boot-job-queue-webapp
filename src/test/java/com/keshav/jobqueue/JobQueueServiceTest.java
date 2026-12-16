package com.keshav.jobqueue;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class JobQueueServiceTest {
    @Test void higherPriorityRunsFirst() {
        JobQueueService service = new JobQueueService();
        service.enqueue("echo", "low", 1, 3);
        service.enqueue("echo", "high", 10, 3);
        JobQueueService.Job processed = service.processNext().orElseThrow();
        assertEquals("high", processed.result());
        assertEquals(JobQueueService.Status.SUCCEEDED, processed.status());
    }
    @Test void fifoWithinSamePriorityAndUppercaseHandler() {
        JobQueueService service = new JobQueueService();
        service.enqueue("uppercase", "first", 5, 3);
        service.enqueue("echo", "second", 5, 3);
        assertEquals("FIRST", service.processNext().orElseThrow().result());
        assertEquals("second", service.processNext().orElseThrow().result());
        assertTrue(service.processNext().isEmpty());
    }
    @Test void failingJobRetriesWithBackoffThenDies() {
        JobQueueService service = new JobQueueService();
        Instant now = Instant.now();
        JobQueueService.Job job = service.enqueue("fail", "boom", 0, 2);
        JobQueueService.Job first = service.processNextAt(now).orElseThrow();
        assertEquals(JobQueueService.Status.FAILED, first.status());
        assertEquals(1, first.attempts());
        assertTrue(first.nextRetryAt().isAfter(now));
        assertTrue(service.processNextAt(now).isEmpty(), "not due yet during backoff");
        JobQueueService.Job second = service.processNextAt(now.plusSeconds(60)).orElseThrow();
        assertEquals(JobQueueService.Status.DEAD, second.status());
        assertEquals(2, second.attempts());
        assertEquals(1L, service.stats().get("DEAD"));
        assertEquals(job.id(), second.id());
    }
    @Test void cancelQueuedJobAndStats() {
        JobQueueService service = new JobQueueService();
        JobQueueService.Job job = service.enqueue("echo", "x", 0, 3);
        assertEquals(JobQueueService.Status.CANCELLED, service.cancel(job.id()).orElseThrow().status());
        assertTrue(service.processNext().isEmpty());
        assertEquals(1L, service.stats().get("CANCELLED"));
        assertTrue(service.get(9999).isEmpty());
    }
}
