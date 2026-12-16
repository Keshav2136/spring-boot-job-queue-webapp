package com.keshav.jobqueue;
import static org.junit.jupiter.api.Assertions.*;
import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ApiKeyAuthFilterTest {
    private boolean run(String configuredKey, String header) throws Exception {
        var filter = new ApiKeyAuthFilter(configuredKey);
        var request = new MockHttpServletRequest("GET", "/api/items");
        if (header != null) request.addHeader("X-API-Key", header);
        var response = new MockHttpServletResponse();
        AtomicBoolean chained = new AtomicBoolean();
        FilterChain chain = (req, res) -> chained.set(true);
        filter.doFilter(request, response, chain);
        if (!chained.get()) assertEquals(401, response.getStatus());
        return chained.get();
    }
    @Test void disabledByDefault() throws Exception { assertTrue(run("", null)); }
    @Test void rejectsMissingOrWrongKey() throws Exception {
        assertFalse(run("s3cret", null));
        assertFalse(run("s3cret", "wrong"));
    }
    @Test void acceptsCorrectKey() throws Exception { assertTrue(run("s3cret", "s3cret")); }
}
