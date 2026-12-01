package com.erainfotechbd.notification_service.domain;

import java.time.Duration;

/** Exponential back-off: delay = base * 2^(attempt-1), capped. attempt is 1-based (the attempt that just failed). */
public record RetryPolicy(int maxAttempts, Duration baseDelay, Duration maxDelay) {

    public boolean exhausted(int attemptsMade) {
        return attemptsMade >= maxAttempts;
    }

    public Duration delayAfter(int attemptsMade) {
        long shift = Math.min(Math.max(attemptsMade - 1, 0), 30);
        long millis = baseDelay.toMillis() * (1L << shift);
        return Duration.ofMillis(Math.min(millis, maxDelay.toMillis()));
    }
}
