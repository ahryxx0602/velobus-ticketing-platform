package com.ticket.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("BE-HIGH-04: ApiRateLimitFilter Unit Tests")
class ApiRateLimitFilterTest {

    @Mock
    private ObjectProvider<StringRedisTemplate> redisProvider;
    @Mock
    private StringRedisTemplate redisTemplate;

    @Test
    @DisplayName("In-memory fallback enforces rate limit on POST /api/v1/auth/login and returns 429 TOO_MANY_REQUESTS")
    void testInMemoryRateLimitOnLogin() throws Exception {
        when(redisProvider.getIfAvailable()).thenReturn(null);
        ApiRateLimitFilter filter = new ApiRateLimitFilter(redisProvider, true, 60, 2, 2, 2);

        FilterChain chain = mock(FilterChain.class);

        // Request 1 & 2 pass
        for (int i = 1; i <= 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            req.setRemoteAddr("203.0.113.10");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertEquals(200, res.getStatus());
            assertEquals("2", res.getHeader("X-RateLimit-Limit"));
        }
        verify(chain, times(2)).doFilter(any(), any());

        // Request 3 is blocked with 429
        MockHttpServletRequest req3 = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        req3.setRemoteAddr("203.0.113.10");
        MockHttpServletResponse res3 = new MockHttpServletResponse();
        filter.doFilter(req3, res3, chain);

        assertEquals(429, res3.getStatus());
        assertEquals("60", res3.getHeader("Retry-After"));
        assertTrue(res3.getContentAsString().contains("TOO_MANY_REQUESTS"));
        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    @DisplayName("Redis-backed limiter enforces limit on /api/v1/auth/register and /api/v1/public/upload")
    @SuppressWarnings("unchecked")
    void testRedisBackedRateLimitOnRegisterAndUpload() throws Exception {
        when(redisProvider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(1L, 3L);

        ApiRateLimitFilter filter = new ApiRateLimitFilter(redisProvider, true, 60, 5, 2, 2);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/api/v1/public/upload");
        req1.setRemoteAddr("198.51.100.5");
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(req1, res1, chain);
        assertEquals(200, res1.getStatus());

        MockHttpServletRequest req2 = new MockHttpServletRequest("POST", "/api/v1/auth/register");
        req2.setRemoteAddr("198.51.100.5");
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(req2, res2, chain);
        assertEquals(429, res2.getStatus());
        assertTrue(res2.getContentAsString().contains("TOO_MANY_REQUESTS"));
    }

    @Test
    @DisplayName("Unprotected endpoints and disabled mode bypass rate limiter")
    void testBypassForUnprotectedEndpointsAndDisabledMode() throws Exception {
        ApiRateLimitFilter enabledFilter = new ApiRateLimitFilter(redisProvider, true, 60, 1, 1, 1);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest catalogReq = new MockHttpServletRequest("GET", "/api/v1/catalog/trips");
        MockHttpServletResponse catalogRes = new MockHttpServletResponse();
        enabledFilter.doFilter(catalogReq, catalogRes, chain);
        assertEquals(200, catalogRes.getStatus());

        ApiRateLimitFilter disabledFilter = new ApiRateLimitFilter(redisProvider, false, 60, 1, 1, 1);
        for (int i = 0; i < 5; i++) {
            MockHttpServletRequest loginReq = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            MockHttpServletResponse loginRes = new MockHttpServletResponse();
            disabledFilter.doFilter(loginReq, loginRes, chain);
            assertEquals(200, loginRes.getStatus());
        }
        verify(chain, times(6)).doFilter(any(), any());
    }

    @Test
    @DisplayName("In-memory fallback hard cap clears active buckets on IP flood and stays bounded")
    void testInMemoryFallbackHardCapClearsActiveBucketsOnFlood() throws Exception {
        when(redisProvider.getIfAvailable()).thenReturn(null);
        int maxBuckets = 5;
        ApiRateLimitFilter filter = new ApiRateLimitFilter(redisProvider, true, 60, 10, 10, 10, maxBuckets);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 1; i <= 20; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            req.setRemoteAddr("192.0.2." + i);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertEquals(200, res.getStatus());
            assertTrue(filter.getLocalCounterSize() <= maxBuckets,
                    "Local fallback map size must never exceed hard cap " + maxBuckets);
        }

        // After 20 unique IPs with cap 5: fills 1..5, clears on 6 -> 6..10, clears on 11 -> 11..15, clears on 16 -> 16..20
        assertEquals(5, filter.getLocalCounterSize());

        // 21st unique IP triggers clear and inserts only itself -> size becomes 1
        MockHttpServletRequest req21 = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        req21.setRemoteAddr("192.0.2.21");
        MockHttpServletResponse res21 = new MockHttpServletResponse();
        filter.doFilter(req21, res21, chain);
        assertEquals(200, res21.getStatus());
        assertEquals(1, filter.getLocalCounterSize());
    }
}
