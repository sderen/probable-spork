package com.selcukgulderen.ticketing.shared.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Token bucket limits. Login and registration are strict and per IP, against password guessing.
 * Everything else is generous and per user, or per IP for anonymous callers.
 * Buckets live in this instance's memory (ADR 0006).
 */
class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitProperties limits;
    private final HandlerExceptionResolver errors;
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(2))   // an idle bucket is full again after one minute
            .maximumSize(100_000)
            .build();

    RateLimitFilter(RateLimitProperties limits, HandlerExceptionResolver errors) {
        this.limits = limits;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ConsumptionProbe probe = bucketFor(request).tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }
        long seconds = TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1;
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
        errors.resolveException(request, response, null, new BusinessException(
                ErrorCode.RATE_LIMITED, "Too many requests. Try again in " + seconds + " seconds."));
    }

    private Bucket bucketFor(HttpServletRequest request) {
        if (request.getRequestURI().startsWith("/api/auth/")) {
            return buckets.get("auth:" + request.getRemoteAddr(), key -> newBucket(limits.authPerMinute()));
        }
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        String key = caller == null ? "ip:" + request.getRemoteAddr() : "user:" + caller.getName();
        return buckets.get(key, k -> newBucket(limits.apiPerMinute()));
    }

    private static Bucket newBucket(int perMinute) {
        return Bucket.builder()
                .addLimit(limit -> limit.capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)))
                .build();
    }
}
