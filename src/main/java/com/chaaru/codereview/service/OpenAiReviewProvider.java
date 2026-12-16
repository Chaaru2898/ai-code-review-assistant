package com.chaaru.codereview.service;

import com.chaaru.codereview.config.AiProperties;
import com.chaaru.codereview.model.Finding;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * OpenAI-compatible chat client. Active only when AI_API_KEY is set; any
 * failure falls back silently to the offline review so a provider outage
 * never breaks code review. Works with any endpoint that speaks the
 * /chat/completions API shape via AI_BASE_URL and AI_MODEL.
 */
@Component
public class OpenAiReviewProvider implements AiReviewProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiReviewProvider.class);
    private static final int MAX_CODE_CHARS = 12_000;

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public OpenAiReviewProvider(AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public Optional<String> summarize(String title, String language, String code,
                                      List<Finding> findings, int score) {
        if (!properties.providerEnabled()) {
            return Optional.empty();
        }
        try {
            String findingList = findings.stream()
                    .limit(20)
                    .map(f -> "- [" + f.severity() + "/" + f.category() + "] line "
                            + f.line() + ": " + f.title())
                    .collect(Collectors.joining("\n"));
            String prompt = "You are a senior software engineer reviewing code. "
                    + "Write a concise review summary (under 200 words): overall assessment, "
                    + "the most important fix first, and one strength. "
                    + "Static analysis already found the issues below; do not repeat them as a list.\n\n"
                    + "Language: " + language + "\nQuality score: " + score + "/100\n"
                    + "Findings:\n" + (findingList.isBlank() ? "(none)" : findingList)
                    + "\n\nCode:\n" + truncate(code);

            Map<String, Object> body = Map.of(
                    "model", properties.model(),
                    "messages", List.of(Map.of("role", "user", "content", prompt)),
                    "temperature", 0.2);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(trimTrailingSlash(properties.baseUrl()) + "/chat/completions"))
                    .timeout(Duration.ofSeconds(45))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + properties.apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("AI provider returned HTTP {}; falling back to offline review",
                        response.statusCode());
                return Optional.empty();
            }
            JsonNode content = objectMapper.readTree(response.body())
                    .path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.asText().isBlank()) {
                return Optional.empty();
            }
            return Optional.of(content.asText().strip());
        } catch (Exception e) {
            log.warn("AI provider call failed ({}); falling back to offline review",
                    e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private String truncate(String code) {
        return code.length() <= MAX_CODE_CHARS ? code
                : code.substring(0, MAX_CODE_CHARS) + "\n... (truncated)";
    }

    private String trimTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
