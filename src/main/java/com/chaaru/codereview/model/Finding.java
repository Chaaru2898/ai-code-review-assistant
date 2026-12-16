package com.chaaru.codereview.model;

/**
 * One review finding. Severity is one of critical / high / medium / low.
 * Category is one of security / bug / performance / maintainability / testing.
 * Line is 1-based; 0 means the finding applies to the whole snippet.
 */
public record Finding(
        String ruleId,
        String severity,
        String category,
        int line,
        String title,
        String message,
        String suggestion,
        String snippet) {

    public int severityRank() {
        return switch (severity) {
            case "critical" -> 0;
            case "high" -> 1;
            case "medium" -> 2;
            default -> 3;
        };
    }

    /** Score penalty for this finding. */
    public double penalty() {
        return switch (severity) {
            case "critical" -> 15.0;
            case "high" -> 8.0;
            case "medium" -> 4.0;
            default -> 1.5;
        };
    }
}
