package com.erainfotechbd.notification_service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.erainfotechbd.notification_service.domain.RetryPolicy;

class RetryPolicyTest {

    private final RetryPolicy policy = new RetryPolicy(5, Duration.ofSeconds(30), Duration.ofMinutes(10));

    @Test
    void backoffDoublesAndIsCapped() {
        assertThat(policy.delayAfter(1)).isEqualTo(Duration.ofSeconds(30));
        assertThat(policy.delayAfter(2)).isEqualTo(Duration.ofSeconds(60));
        assertThat(policy.delayAfter(3)).isEqualTo(Duration.ofSeconds(120));
        assertThat(policy.delayAfter(10)).isEqualTo(Duration.ofMinutes(10));
        assertThat(policy.delayAfter(500)).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    void exhaustedAtMaxAttempts() {
        assertThat(policy.exhausted(4)).isFalse();
        assertThat(policy.exhausted(5)).isTrue();
    }
}
