package com.maahish.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.maahish.common.constants.AppConstants;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CsrfProtectionFilterTest {

    private static final String PROD_ORIGINS =
            "https://themaahish.com,https://www.themaahish.com,https://maahish-react-frontend.onrender.com";

    private ObjectMapper objectMapper;
    private CsrfProtectionFilter prodFilter;
    private CsrfProtectionFilter localFilter;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        prodFilter = new CsrfProtectionFilter(PROD_ORIGINS, true, objectMapper);
        localFilter = new CsrfProtectionFilter("http://localhost:5173,http://localhost:3000", false, objectMapper);
    }

    @Test
    void safeMethods_bypassCsrfValidation() throws Exception {
        for (String method : new String[]{"GET", "HEAD", "OPTIONS"}) {
            MockHttpServletRequest request = new MockHttpServletRequest(method, "/v1/products");
            request.setServletPath("/v1/products");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);

            prodFilter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            assertEquals(HttpStatus.OK.value(), response.getStatus());
        }
    }

    @Test
    void stateChangingRequests_withValidHeaderAndTrustedOrigin_succeed() throws Exception {
        String[][] cases = {
                {"POST", "/v1/auth/login", "https://themaahish.com"},
                {"POST", "/v1/auth/refresh-token", "https://www.themaahish.com"},
                {"POST", "/v1/auth/logout", "https://maahish-react-frontend.onrender.com"},
                {"POST", "/v1/cart/items", "https://themaahish.com"},
                {"PUT", "/v1/addresses/1", "https://www.themaahish.com"},
                {"PATCH", "/v1/admin/orders/1/status", "https://maahish-react-frontend.onrender.com"},
                {"DELETE", "/v1/cart/items/1", "https://themaahish.com"},
                {"POST", "/v1/payments/initiate", "https://www.themaahish.com"},
                {"POST", "/v1/seller/products", "https://themaahish.com"}
        };

        for (String[] testCase : cases) {
            MockHttpServletRequest request = new MockHttpServletRequest(testCase[0], testCase[1]);
            request.setServletPath(testCase[1]);
            request.addHeader(AppConstants.CSRF_HEADER_NAME, AppConstants.CSRF_HEADER_VALUE);
            request.addHeader(HttpHeaders.ORIGIN, testCase[2]);
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);

            prodFilter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            assertEquals(HttpStatus.OK.value(), response.getStatus());
        }
    }

    @Test
    void stateChangingRequest_withValidHeaderAndTrustedReferer_succeedsWhenOriginAbsent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/checkout");
        request.setServletPath("/v1/checkout");
        request.addHeader(AppConstants.CSRF_HEADER_NAME, AppConstants.CSRF_HEADER_VALUE);
        request.addHeader(HttpHeaders.REFERER, "https://www.themaahish.com/checkout?step=2");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        prodFilter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void stateChangingRequest_withoutCustomHeader_returns403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/cart/items");
        request.setServletPath("/v1/cart/items");
        request.addHeader(HttpHeaders.ORIGIN, "https://themaahish.com");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        prodFilter.doFilter(request, response, chain);

        verify(chain, never()).doFilter(request, response);
        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertTrue(response.getContentAsString().contains(AppConstants.CSRF_ERROR_CODE));
    }

    @Test
    void stateChangingRequest_withInvalidCustomHeader_returns403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/v1/addresses/1");
        request.setServletPath("/v1/addresses/1");
        request.addHeader(AppConstants.CSRF_HEADER_NAME, "fetch");
        request.addHeader(HttpHeaders.ORIGIN, "https://themaahish.com");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        prodFilter.doFilter(request, response, chain);

        verify(chain, never()).doFilter(request, response);
        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
    }

    @Test
    void stateChangingRequest_fromUntrustedOrigin_returns403() throws Exception {
        String[] badOrigins = {
                "https://evil.com",
                "https://themaahish.com.evil.com",
                "http://themaahish.com",
                "null",
                "http://localhost:5173"
        };

        for (String origin : badOrigins) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/payments/initiate");
            request.setServletPath("/v1/payments/initiate");
            request.addHeader(AppConstants.CSRF_HEADER_NAME, AppConstants.CSRF_HEADER_VALUE);
            request.addHeader(HttpHeaders.ORIGIN, origin);
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);

            prodFilter.doFilter(request, response, chain);

            verify(chain, never()).doFilter(request, response);
            assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
            assertTrue(response.getContentAsString().contains(AppConstants.CSRF_ERROR_CODE));
        }
    }

    @Test
    void stateChangingRequest_withoutOriginAndReferer_returns403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/auth/refresh-token");
        request.setServletPath("/v1/auth/refresh-token");
        request.addHeader(AppConstants.CSRF_HEADER_NAME, AppConstants.CSRF_HEADER_VALUE);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        prodFilter.doFilter(request, response, chain);

        verify(chain, never()).doFilter(request, response);
        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
    }

    @Test
    void razorpayWebhook_bypassesBrowserCsrfCheck() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/webhooks/razorpay");
        request.setServletPath("/v1/webhooks/razorpay");
        request.addHeader("X-Razorpay-Signature", "hmac_signature_value");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        prodFilter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertEquals(HttpStatus.OK.value(), response.getStatus());
    }

    @Test
    void localProfile_allowsConfiguredLocalhostOrigin() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/auth/login");
        request.setServletPath("/v1/auth/login");
        request.addHeader(AppConstants.CSRF_HEADER_NAME, AppConstants.CSRF_HEADER_VALUE);
        request.addHeader(HttpHeaders.ORIGIN, "http://localhost:5173");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        localFilter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }
}
