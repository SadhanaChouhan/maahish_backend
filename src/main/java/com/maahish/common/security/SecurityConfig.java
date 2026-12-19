package com.maahish.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.maahish.common.constants.AppConstants;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final CustomUserDetailsService userDetailsService;
    private final Environment environment;
    private final CorsConfigurationSource corsConfigurationSource;
    private final ObjectMapper objectMapper;

    @Value("${maahish.cors.allowed-origins}")
    private String allowedOrigins;

    private boolean isProductionProfile() {
        return Arrays.asList(environment.getActiveProfiles()).contains("prod");
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        CsrfProtectionFilter csrfProtectionFilter = new CsrfProtectionFilter(
                allowedOrigins,
                isProductionProfile(),
                objectMapper
        );

        http
                // Stateless cross-site cookie API: built-in session/cookie CSRF tokens cannot be read
                // across domains; CsrfProtectionFilter enforces X-Requested-With + Origin/Referer validation.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .headers(headers -> {
                    if (isProductionProfile()) {
                        headers.httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31536000));
                    }
                })
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    var registry = auth
                        .requestMatchers("/v1/auth/**").permitAll()
                        .requestMatchers("/health", "/actuator/health").permitAll();
                    if (isProductionProfile()) {
                        registry.requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**")
                                .denyAll()
                                .requestMatchers("/actuator/**").denyAll();
                    } else {
                        registry.requestMatchers("/actuator/**").permitAll()
                                .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**")
                                .permitAll();
                    }
                    registry
                        .requestMatchers(HttpMethod.GET, "/v1/products/**", "/v1/categories/**", "/v1/fabric-types/**", "/v1/home").permitAll()
                        .requestMatchers(HttpMethod.GET, "/v1/delivery/**", "/v1/locations/**", "/v1/shipping/offers").permitAll()
                        .requestMatchers(HttpMethod.POST, "/v1/orders/track").permitAll()
                        .requestMatchers(HttpMethod.POST, "/v1/sellers/register").permitAll()
                        .requestMatchers(HttpMethod.POST, "/v1/webhooks/**").permitAll()
                        .requestMatchers(AppConstants.ADMIN_URLS).hasRole("ADMIN")
                        .requestMatchers(AppConstants.SELLER_URLS).hasRole("SELLER")
                        .anyRequest().authenticated();
                })
                .authenticationProvider(authenticationProvider())
                .addFilterAfter(csrfProtectionFilter, CorsFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
