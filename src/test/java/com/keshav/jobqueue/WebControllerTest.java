package com.keshav.jobqueue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class WebControllerTest {
    @Autowired MockMvc mvc;

    @Test void homeRendersDashboard() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk())
           .andExpect(content().string(containsString("Job Queue")))
           .andExpect(content().string(containsString("Enqueue a job")));
    }
    @Test void formEnqueueProcessAndApiStillWork() throws Exception {
        mvc.perform(post("/jobs").param("type", "uppercase").param("payload", "web ui job")
                .param("priority", "99").param("maxAttempts", "3"))
           .andExpect(status().is3xxRedirection());
        mvc.perform(post("/jobs/process-next")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/")).andExpect(status().isOk())
           .andExpect(content().string(containsString("WEB UI JOB")))
           .andExpect(content().string(containsString("SUCCEEDED")));
        mvc.perform(get("/api/jobs/stats")).andExpect(status().isOk())
           .andExpect(content().string(containsString("SUCCEEDED")));
        mvc.perform(get("/healthz")).andExpect(status().isOk());
    }
}
