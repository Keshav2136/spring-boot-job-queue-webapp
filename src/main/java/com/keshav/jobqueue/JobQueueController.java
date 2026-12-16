package com.keshav.jobqueue;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
public class JobQueueController {
    private final JobQueueService service;
    public JobQueueController(JobQueueService service) { this.service = service; }

    public record EnqueueRequest(@NotBlank @Size(max = 100) String type,
                                 @Size(max = 5000) String payload,
                                 @Min(-100) @Max(100) Integer priority,
                                 @Min(1) @Max(10) Integer maxAttempts) {}

    @GetMapping("/healthz")
    public Map<String, Object> health() { return Map.of("status", "ok", "stats", service.stats()); }

    @PostMapping("/api/jobs")
    public ResponseEntity<JobQueueService.Job> enqueue(@Valid @RequestBody EnqueueRequest request) {
        JobQueueService.Job job = service.enqueue(request.type().trim(), request.payload(),
            request.priority() == null ? 0 : request.priority(),
            request.maxAttempts() == null ? 3 : request.maxAttempts());
        return ResponseEntity.status(HttpStatus.CREATED).body(job);
    }

    @GetMapping("/api/jobs")
    public List<JobQueueService.Job> list(@RequestParam(required = false) JobQueueService.Status status) {
        return service.list(status);
    }

    @GetMapping("/api/jobs/{id}")
    public ResponseEntity<JobQueueService.Job> get(@PathVariable long id) {
        return service.get(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/jobs/process-next")
    public ResponseEntity<?> processNext() {
        return service.processNext()
            .<ResponseEntity<?>>map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.ok(Map.of("message", "no due jobs")));
    }

    @PostMapping("/api/jobs/{id}/cancel")
    public ResponseEntity<JobQueueService.Job> cancel(@PathVariable long id) {
        return service.cancel(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/jobs/stats")
    public Map<String, Long> stats() { return service.stats(); }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }
}
