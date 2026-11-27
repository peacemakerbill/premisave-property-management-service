package com.premisave.property.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Which websites may call this service. It is handed to Spring Security (see SecurityConfig), so a browser's preflight
 * request is answered before the sign in check. A CorsFilter bean cannot do that: it runs after the security chain, which
 * refuses the preflight, and the browser then reports a network error that the app shows as "offline".
 */
@Configuration
public class CorsConfig {

    // Comma separated, set with CORS_ALLOWED_ORIGINS. A single "*" opens the API to every site and
    // is only meant for local experiments, so credentials are switched off when it is used.
    @Value("${cors.allowed-origins}")
    private List<String> allowedOrigins;

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        // Built for every request, so changed web origins apply at once.
        return request -> {
            CorsConfiguration config = new CorsConfiguration();
            if (allowedOrigins.contains("*")) {
                config.setAllowedOriginPatterns(List.of("*"));
                config.setAllowCredentials(false);
            } else {
                config.setAllowedOrigins(allowedOrigins.stream().map(String::trim).toList());
                config.setAllowCredentials(true);
            }
            config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
            config.setAllowedHeaders(List.of("*"));
            // Without this a browser hides Retry-After from the frontend, which the 503 "service
            // offline" answers use to tell it when to try again.
            config.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER));
            config.setMaxAge(3600L);
            return config;
        };
    }
}
