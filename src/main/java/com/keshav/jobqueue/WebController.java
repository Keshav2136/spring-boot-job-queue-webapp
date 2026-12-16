package com.keshav.jobqueue;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Server-rendered web UI (Thymeleaf) over the same JobQueueService as the REST API. */
@Controller
public class WebController {
    private final JobQueueService service;
    public WebController(JobQueueService service) { this.service = service; }

    @GetMapping("/")
    public String home(@RequestParam(required = false) JobQueueService.Status status, Model model) {
        model.addAttribute("jobs", service.list(status));
        model.addAttribute("stats", service.stats());
        model.addAttribute("statuses", JobQueueService.Status.values());
        model.addAttribute("status", status);
        return "index";
    }

    @PostMapping("/jobs")
    public String enqueue(@RequestParam String type,
                          @RequestParam(required = false) String payload,
                          @RequestParam(defaultValue = "0") int priority,
                          @RequestParam(defaultValue = "3") int maxAttempts,
                          RedirectAttributes flash) {
        try {
            var job = service.enqueue(type.trim(), payload, priority, maxAttempts);
            flash.addFlashAttribute("message", "Job #" + job.id() + " queued (" + job.type() + ").");
        } catch (RuntimeException e) { flash.addFlashAttribute("error", e.getMessage()); }
        return "redirect:/";
    }

    @PostMapping("/jobs/process-next")
    public String processNext(RedirectAttributes flash) {
        service.processNext().ifPresentOrElse(
            job -> flash.addFlashAttribute("message",
                    "Processed job #" + job.id() + ": " + job.status()
                    + (job.result() != null ? " -> " + job.result() : "")
                    + (job.lastError() != null ? " (" + job.lastError() + ")" : "")),
            () -> flash.addFlashAttribute("message", "No due job to process."));
        return "redirect:/";
    }

    @PostMapping("/jobs/{id}/cancel")
    public String cancel(@PathVariable long id, RedirectAttributes flash) {
        service.cancel(id).ifPresentOrElse(
            job -> flash.addFlashAttribute("message", "Job #" + id + " is now " + job.status() + "."),
            () -> flash.addFlashAttribute("error", "Job #" + id + " not found."));
        return "redirect:/";
    }
}
