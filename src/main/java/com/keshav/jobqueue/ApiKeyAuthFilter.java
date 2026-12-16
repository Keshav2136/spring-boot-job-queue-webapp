package com.keshav.jobqueue;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Optional API-key gate for /api/**. Disabled when API_KEY is unset/blank
 * (the default, so local runs and tests need no secret). When set, callers
 * must send the same value in the X-API-Key header. The web UI, /healthz
 * and (for the shortener) redirect routes are intentionally not covered:
 * a browser cannot attach this header, so do not expose the dashboard
 * publicly without putting real auth in front of it. See README (JWT).
 */
@Component
public class ApiKeyAuthFilter extends OncePerRequestFilter {
    private final byte[] expectedKey;

    public ApiKeyAuthFilter(@Value("${app.auth.api-key:}") String apiKey) {
        this.expectedKey = apiKey == null || apiKey.isBlank()
                ? null : apiKey.trim().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return expectedKey == null || !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String provided = request.getHeader("X-API-Key");
        boolean ok = provided != null && MessageDigest.isEqual(
                expectedKey, provided.trim().getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"missing or invalid X-API-Key\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
