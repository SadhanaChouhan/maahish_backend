
package com.maahish.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@Slf4j
public class CorsConfig {

    private final ConfigurableEnvironment environment;

    @Value("${maahish.cors.allowed-origins}")
    private String allowedOrigins;

    public CorsConfig(ConfigurableEnvironment environment) {
        this.environment = environment;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        log.info("ACTIVE PROFILES: {}",
                Arrays.toString(environment.getActiveProfiles()));

        log.info("RAW ENV VARIABLE: {}",
                System.getenv("CORS_ALLOWED_ORIGINS"));

        log.info("SPRING RESOLVED PROPERTY: {}",
                environment.getProperty("maahish.cors.allowed-origins"));

        log.info("VALUE IN @Value: {}", allowedOrigins);

        log.info("MAAHISH_CORS_ALLOWED_ORIGINS ENV: {}",
                System.getenv("MAAHISH_CORS_ALLOWED_ORIGINS"));

        for (PropertySource<?> propertySource : environment.getPropertySources()) {
            Object value = propertySource.getProperty(
                    "maahish.cors.allowed-origins"
            );

            if (value != null) {
                log.info("CORS PROPERTY SOURCE: {} = {}",
                        propertySource.getName(), value);
            }
        }

        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();

        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origins);

        log.info("CORS ALLOWED ORIGINS: {}", origins);

        config.setAllowedMethods(List.of(
                "GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"
        ));

        config.setAllowedHeaders(List.of(
                "Content-Type",
                "Accept",
                "Origin",
                "Authorization",
                "X-Requested-With",
                "Cache-Control",
                "Pragma"
        ));

        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", config);

        return source;
    }
}
