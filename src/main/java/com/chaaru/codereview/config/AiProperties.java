package com.chaaru.codereview.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Optional AI provider settings. When {@code apiKey} is blank the app runs
 * fully offline with the rule-based review engine and makes no network calls.
 */
@ConfigurationProperties(prefix = "ai")
public record AiProperties(String apiKey, String baseUrl, String model) {

    public boolean providerEnabled() {
        return apiKey != null && !apiKey.isBlank();
    }
}
