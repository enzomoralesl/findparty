package com.findparty.api.security.ratelimit;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private static RateLimitPolicy policy(String method, String path) {
        return RateLimitFilter.policyFor(new MockHttpServletRequest(method, path));
    }

    @Test
    void readsAreNotLimited() {
        assertThat(policy("GET", "/api/v1/parties")).isNull();
        assertThat(policy("HEAD", "/api/v1/parties")).isNull();
        assertThat(policy("OPTIONS", "/api/v1/auth/login")).isNull();
    }

    @Test
    void authEndpointsHaveTheirOwnPolicies() {
        assertThat(policy("POST", "/api/v1/auth/login")).isEqualTo(RateLimitPolicy.LOGIN);
        assertThat(policy("POST", "/api/v1/auth/register")).isEqualTo(RateLimitPolicy.REGISTER);
        assertThat(policy("POST", "/api/v1/auth/refresh")).isEqualTo(RateLimitPolicy.REFRESH);
    }

    @Test
    void endpointsThatSendEmailShareTheStrictestPolicy() {
        assertThat(policy("POST", "/api/v1/auth/forgot-password")).isEqualTo(RateLimitPolicy.ACCOUNT_MAIL);
        assertThat(policy("POST", "/api/v1/auth/resend-verification")).isEqualTo(RateLimitPolicy.ACCOUNT_MAIL);
        assertThat(policy("POST", "/api/v1/users/me/email")).isEqualTo(RateLimitPolicy.ACCOUNT_MAIL);
        assertThat(RateLimitPolicy.ACCOUNT_MAIL.capacity()).isEqualTo(5);
        assertThat(RateLimitPolicy.ACCOUNT_MAIL.period()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void otherWritesFallIntoTheGeneralPolicy() {
        assertThat(policy("POST", "/api/v1/uploads/presign")).isEqualTo(RateLimitPolicy.PRESIGN);
        assertThat(policy("POST", "/api/v1/reports")).isEqualTo(RateLimitPolicy.REPORT);
        assertThat(policy("PUT", "/api/v1/parties/abc/like")).isEqualTo(RateLimitPolicy.WRITE);
        assertThat(policy("POST", "/api/v1/auth/reset-password")).isEqualTo(RateLimitPolicy.WRITE);
        assertThat(policy("PUT", "/files/upload")).isNull();
    }
}
