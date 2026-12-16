package com.chaaru.codereview.dto;

import com.chaaru.codereview.model.Finding;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class Dtos {

    private Dtos() {
    }

    public record CreateReviewRequest(
            @Size(max = 200, message = "title must be at most 200 characters")
            String title,

            @Pattern(regexp = "(?i)java|python|javascript|typescript|sql|auto|",
                    message = "language must be java, python, javascript, typescript, sql or auto")
            String language,

            @NotBlank(message = "code must not be blank")
            @Size(max = 100_000, message = "code must be at most 100000 characters")
            String code) {
    }

    public record Metrics(
            int totalLines,
            int codeLines,
            int commentLines,
            int methodCount,
            int longestMethodLines,
            int cyclomaticComplexity,
            int maxNestingDepth,
            int longestLineLength,
            String complexityRating) {
    }

    public record ReviewResponse(
            Long id,
            String title,
            String language,
            String code,
            int score,
            String grade,
            String summary,
            String reviewMode,
            String aiSummary,
            Map<String, Long> severityCounts,
            Map<String, Long> categoryCounts,
            Metrics metrics,
            List<Finding> findings,
            List<String> testSuggestions,
            Instant createdAt) {
    }

    public record ReviewSummary(
            Long id,
            String title,
            String language,
            int score,
            String grade,
            String reviewMode,
            int findingCount,
            int criticalCount,
            int highCount,
            int totalLines,
            Instant createdAt) {
    }

    public record ErrorResponse(String error, String message) {
    }
}
