package com.porto.ciops.coa.pop.driftlens.shared.security.filter;

import io.github.resilience4j.ratelimiter.*;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.*;
import java.time.Duration;
import java.util.UUID;

@Component
public class RequestLimitsFilter extends OncePerRequestFilter {

    private final RateLimiter limiter =
            RateLimiter.of(
                    "http",
                    RateLimiterConfig.custom()
                            .limitForPeriod(100)
                            .limitRefreshPeriod(Duration.ofSeconds(1))
                            .timeoutDuration(Duration.ZERO)
                            .build());

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String correlation = UUID.randomUUID().toString();
        response.setHeader("X-Correlation-ID", correlation);
        try (var ignored = MDC.putCloseable("correlationId", correlation)) {
            if (!limiter.acquirePermission()) {
                error(response, 429, "CollectionSubmission rate exceeded");
                return;
            }
            if (request.getContentLengthLong() > 1_048_576) {
                error(response, 413, "CollectionSubmission body too large");
                return;
            }
            if (java.util.Set.of("POST", "PUT", "PATCH").contains(request.getMethod())) {
                byte[] body = request.getInputStream().readNBytes(1_048_577);
                if (body.length > 1_048_576) {
                    error(response, 413, "CollectionSubmission body too large");
                    return;
                }
                var wrapped = new CachedBodyHttpServletRequest(request, body);
                chain.doFilter(wrapped, response);
            } else chain.doFilter(request, response);
        }
    }

    private void error(HttpServletResponse response, int status, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.getWriter()
                .write(
                        "{\"type\":\"about:blank\",\"status\":"
                                + status
                                + ",\"title\":\"CollectionSubmission rejected\",\"detail\":\""
                                + detail
                                + "\"}");
    }
}
