package com.chaaru.codereview.service;

import com.chaaru.codereview.model.Finding;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Suggests concrete unit test cases from the findings and the methods found
 * in the snippet: happy path, boundary, null/empty input, and a regression
 * test for each serious finding category.
 */
@Component
public class TestSuggestionService {

    private final MetricsService metricsService;

    public TestSuggestionService(MetricsService metricsService) {
        this.metricsService = metricsService;
    }

    public List<String> suggest(String code, String language, List<Finding> findings) {
        Set<String> suggestions = new LinkedHashSet<>();
        String[] lines = code.split("\n", -1);
        List<MetricsService.MethodSpan> methods = metricsService.methodSpans(lines, language);

        for (MetricsService.MethodSpan method : methods) {
            if (suggestions.size() >= 4) {
                break;
            }
            suggestions.add(method.name() + ": returns the expected result for a typical valid input (happy path).");
            suggestions.add(method.name() + ": handles null / empty input without throwing an unexpected exception.");
        }
        if (methods.isEmpty()) {
            suggestions.add("Main flow: run the snippet with typical input and assert the expected output.");
            suggestions.add("Edge case: run with empty input and confirm it fails gracefully with a clear error.");
        }

        boolean hasSecurity = findings.stream().anyMatch(f -> f.category().equals("security"));
        boolean hasBug = findings.stream().anyMatch(f -> f.category().equals("bug"));
        boolean hasPerformance = findings.stream().anyMatch(f -> f.category().equals("performance"));

        if (hasSecurity) {
            suggestions.add("Security regression: pass an injection-style payload (for example ' OR '1'='1) and assert it is treated as data, not executed.");
            suggestions.add("Security: verify no secret value appears in logs, error messages, or API responses.");
        }
        if (hasBug) {
            suggestions.add("Error path: force the underlying call to fail and assert the error is logged and surfaced, not swallowed.");
            suggestions.add("Boundary: test the smallest and largest allowed values, plus one just outside each limit.");
        }
        if (hasPerformance) {
            suggestions.add("Performance: run with a large input (for example 1000 items) and assert the number of database calls stays constant.");
        }
        suggestions.add("Regression: add a test that fails on the current code for the highest-severity finding, then fix until it passes.");

        return new ArrayList<>(suggestions).subList(0, Math.min(8, suggestions.size()));
    }
}
