package com.maahish.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.maahish.common.constants.AppConstants;
import com.maahish.common.dto.response.ErrorResponse;
import com.maahish.config.CorsConfig;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Stateless CSRF protection for cross-site cookie-authenticated REST APIs.
 *
 * Enforces two independent browser-enforced checks on every state-changing request
 * (POST, PUT, PATCH, DELETE, etc.), except server-to-server HMAC-verified webhooks:
 * 1. Required custom header: X-Requested-With: XMLHttpRequest (blocks HTML forms and simple cross-site requests).
 * 2. Strict Origin/Referer validation against the configured trusted origins allowlist.
 */
@Slf4j
public class CsrfProtectionFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of(
            HttpMethod.GET.name(),
            HttpMethod.HEAD.name(),
            HttpMethod.OPTIONS.name()
    );

    private static final RequestMatcher WEBHOOK_MATCHER =
            new AntPathRequestMatcher("/v1/webhooks/**", HttpMethod.POST.name());

    private final Set<String> trustedOrigins;
    private final boolean productionProfile;
    private final ObjectMapper objectMapper;

    public CsrfProtectionFilter(
            String rawAllowedOrigins,
            boolean productionProfile,
            ObjectMapper objectMapper) {
        this.trustedOrigins = CorsConfig.parseAllowedOrigins(rawAllowedOrigins).stream()
                .map(CsrfProtectionFilter::extractOrigin)
                .filter(StringUtils::hasText)
                .collect(Collectors.toUnmodifiableSet());
        this.productionProfile = productionProfile;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        String method = request.getMethod();
        if (method != null && SAFE_METHODS.contains(method.toUpperCase(Locale.ROOT))) {
            filterChain.doFilter(request, response);
            return;
        }

        if (WEBHOOK_MATCHER.matches(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String requestedWith = request.getHeader(AppConstants.CSRF_HEADER_NAME);
        if (!AppConstants.CSRF_HEADER_VALUE.equals(requestedWith)) {
            reject(request, response, "missing or invalid X-Requested-With header");
            return;
        }

        if (!hasTrustedOriginOrReferer(request)) {
            reject(request, response, "missing or untrusted Origin/Referer header");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean hasTrustedOriginOrReferer(HttpServletRequest request) {
        String originHeader = request.getHeader(HttpHeaders.ORIGIN);
        if (StringUtils.hasText(originHeader)) {
            String normalizedOrigin = extractOrigin(originHeader);
            return isAllowedOrigin(normalizedOrigin, request);
        }

        String refererHeader = request.getHeader(HttpHeaders.REFERER);
        if (StringUtils.hasText(refererHeader)) {
            String normalizedRefererOrigin = extractOrigin(refererHeader);
            return isAllowedOrigin(normalizedRefererOrigin, request);
        }

        return false;
    }

    private boolean isAllowedOrigin(String candidateOrigin, HttpServletRequest request) {
        if (!StringUtils.hasText(candidateOrigin)) {
            return false;
        }
        if (trustedOrigins.contains(candidateOrigin)) {
            return true;
        }
        if (!productionProfile) {
            String sameOrigin = buildRequestOrigin(request);
            return candidateOrigin.equals(sameOrigin);
        }
        return false;
    }

    static String extractOrigin(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            return null;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!StringUtils.hasText(scheme) || !StringUtils.hasText(host)) {
                return null;
            }
            String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(normalizedScheme) && !"https".equals(normalizedScheme)) {
                return null;
            }
            String normalizedHost = host.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            boolean isDefaultPort = (port == -1)
                    || ("http".equals(normalizedScheme) && port == 80)
                    || ("https".equals(normalizedScheme) && port == 443);
            return isDefaultPort
                    ? normalizedScheme + "://" + normalizedHost
                    : normalizedScheme + "://" + normalizedHost + ":" + port;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String buildRequestOrigin(HttpServletRequest request) {
        String scheme = request.getScheme();
        String host = request.getServerName();
        if (!StringUtils.hasText(scheme) || !StringUtils.hasText(host)) {
            return null;
        }
        String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        int port = request.getServerPort();
        boolean isDefaultPort = (port <= 0)
                || ("http".equals(normalizedScheme) && port == 80)
                || ("https".equals(normalizedScheme) && port == 443);
        return isDefaultPort
                ? normalizedScheme + "://" + normalizedHost
                : normalizedScheme + "://" + normalizedHost + ":" + port;
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, String reason) throws IOException {
        log.warn("CSRF rejected request method={} path={} origin={} reason={}",
                request.getMethod(),
                request.getServletPath(),
                request.getHeader(HttpHeaders.ORIGIN),
                reason);

        ErrorResponse error = ErrorResponse.of(
                "CSRF validation failed",
                AppConstants.CSRF_ERROR_CODE,
                HttpStatus.FORBIDDEN.value()
        );
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
