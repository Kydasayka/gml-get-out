package ru.gml.gmlgetout.api;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RetryPolicyTest {
    @Test
    void retriesRateLimitAndHonoursRetryAfter() {
        RetryPolicy.Decision decision = RetryPolicy.decide(0, 3, 429, Map.of("Retry-After", List.of("5")),
                500, 120, null);
        assertTrue(decision.retry());
        assertEquals(5000, decision.delayMs());
    }

    @Test
    void capsRetryAfter() {
        RetryPolicy.Decision decision = RetryPolicy.decide(0, 3, 429, Map.of("Retry-After", List.of("9999")),
                500, 30, null);
        assertTrue(decision.retry());
        assertEquals(30_000, decision.delayMs());
    }

    @Test
    void doesNotRetryClientErrors() {
        assertFalse(RetryPolicy.decide(0, 3, 400, Map.of(), 500, 120, null).retry());
        assertFalse(RetryPolicy.decide(0, 3, 404, Map.of(), 500, 120, null).retry());
    }

    @Test
    void backsOffAndStopsAtTheLimit() {
        assertEquals(500, RetryPolicy.backoff(0, 500));
        assertEquals(1000, RetryPolicy.backoff(1, 500));
        assertEquals(2000, RetryPolicy.backoff(2, 500));
        assertFalse(RetryPolicy.decide(3, 3, 503, Map.of(), 500, 120, null).retry());
    }

    @Test
    void retriesTransientNetworkErrors() {
        assertTrue(RetryPolicy.decide(0, 2, 0, Map.of(), 100, 10, new java.io.IOException("reset")).retry());
    }
}
