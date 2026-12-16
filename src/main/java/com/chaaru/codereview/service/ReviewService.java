package com.chaaru.codereview.service;

import com.chaaru.codereview.dto.Dtos.Metrics;
import com.chaaru.codereview.dto.Dtos.ReviewResponse;
import com.chaaru.codereview.dto.Dtos.ReviewSummary;
import com.chaaru.codereview.model.Finding;
import com.chaaru.codereview.model.ReviewEntity;
import com.chaaru.codereview.repository.ReviewRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewService {

    public static final int MAX_CODE_CHARS = 100_000;

    private final ReviewRepository repository;
    private final RuleEngine ruleEngine;
    private final MetricsService metricsService;
    private final LanguageDetector languageDetector;
    private final TestSuggestionService testSuggestionService;
    private final AiReviewProvider aiReviewProvider;
    private final ObjectMapper objectMapper;

    public ReviewService(ReviewRepository repository,
                         RuleEngine ruleEngine,
                         MetricsService metricsService,
                         LanguageDetector languageDetector,
                         TestSuggestionService testSuggestionService,
                         AiReviewProvider aiReviewProvider,
                         ObjectMapper objectMapper) {
        this.repository = repository;
        this.ruleEngine = ruleEngine;
        this.metricsService = metricsService;
        this.languageDetector = languageDetector;
        this.testSuggestionService = testSuggestionService;
        this.aiReviewProvider = aiReviewProvider;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ReviewResponse createReview(String title, String requestedLanguage, String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code must not be blank");
        }
        if (code.length() > MAX_CODE_CHARS) {
            throw new IllegalArgumentException(
                    "code must be at most " + MAX_CODE_CHARS + " characters");
        }
        String language = languageDetector.resolve(requestedLanguage, code);
        String safeTitle = (title == null || title.isBlank())
                ? "Untitled " + language + " review" : title.strip();

        List<Finding> findings = ruleEngine.review(code, language);
        Metrics metrics = metricsService.analyze(code, language);
        int score = ruleEngine.score(findings);
        List<String> testSuggestions = testSuggestionService.suggest(code, language, findings);

        Optional<String> aiSummary = aiReviewProvider.summarize(
                safeTitle, language, code, findings, score);
        String reviewMode = aiSummary.isPresent() ? "ai-assisted" : "offline-rules";

        ReviewEntity entity = new ReviewEntity(safeTitle, language, code);
        entity.setScore(score);
        entity.setGrade(ruleEngine.grade(score));
        entity.setSummary(buildSummary(findings, score, language));
        entity.setReviewMode(reviewMode);
        entity.setAiSummary(aiSummary.orElse(null));
        entity.setTotalLines(metrics.totalLines());
        entity.setCodeLines(metrics.codeLines());
        entity.setMethodCount(metrics.methodCount());
        entity.setCyclomaticComplexity(metrics.cyclomaticComplexity());
        entity.setMaxNestingDepth(metrics.maxNestingDepth());
        entity.setFindingCount(findings.size());
        entity.setCriticalCount((int) countSeverity(findings, "critical"));
        entity.setHighCount((int) countSeverity(findings, "high"));
        entity.setFindingsJson(writeJson(findings));
        entity.setTestSuggestionsJson(writeJson(testSuggestions));

        ReviewEntity saved = repository.save(entity);
        return toResponse(saved, findings, testSuggestions, metrics);
    }

    @Transactional(readOnly = true)
    public List<ReviewSummary> history() {
        return repository.findAllByOrderByCreatedAtDesc().stream()
                .map(e -> new ReviewSummary(e.getId(), e.getTitle(), e.getLanguage(),
                        e.getScore(), e.getGrade(), e.getReviewMode(), e.getFindingCount(),
                        e.getCriticalCount(), e.getHighCount(), e.getTotalLines(),
                        e.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ReviewResponse getReview(Long id) {
        ReviewEntity entity = repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("review " + id + " not found"));
        List<Finding> findings = readJson(entity.getFindingsJson(),
                new TypeReference<List<Finding>>() {});
        List<String> suggestions = readJson(entity.getTestSuggestionsJson(),
                new TypeReference<List<String>>() {});
        Metrics metrics = metricsService.analyze(entity.getCode(), entity.getLanguage());
        return toResponse(entity, findings, suggestions, metrics);
    }

    @Transactional
    public void deleteReview(Long id) {
        if (!repository.existsById(id)) {
            throw new NoSuchElementException("review " + id + " not found");
        }
        repository.deleteById(id);
    }

    private ReviewResponse toResponse(ReviewEntity e, List<Finding> findings,
                                      List<String> suggestions, Metrics metrics) {
        return new ReviewResponse(e.getId(), e.getTitle(), e.getLanguage(), e.getCode(),
                e.getScore(), e.getGrade(), e.getSummary(), e.getReviewMode(),
                e.getAiSummary(), severityCounts(findings), categoryCounts(findings),
                metrics, findings, suggestions, e.getCreatedAt());
    }

    private String buildSummary(List<Finding> findings, int score, String language) {
        if (findings.isEmpty()) {
            return "No issues found by the rule engine. Clean " + language
                    + " code - score " + score + "/100. Keep the tests coming.";
        }
        long critical = countSeverity(findings, "critical");
        long high = countSeverity(findings, "high");
        StringBuilder sb = new StringBuilder();
        sb.append(findings.size()).append(findings.size() == 1 ? " finding" : " findings")
                .append(" in this ").append(language).append(" code, score ")
                .append(score).append("/100.");
        if (critical > 0) {
            sb.append(" Fix the ").append(critical)
                    .append(critical == 1 ? " critical issue" : " critical issues")
                    .append(" first - they are security or data-loss risks.");
        } else if (high > 0) {
            sb.append(" Start with the ").append(high)
                    .append(high == 1 ? " high-severity issue." : " high-severity issues.");
        } else {
            sb.append(" Nothing critical; work through the list top-down.");
        }
        return sb.toString();
    }

    private long countSeverity(List<Finding> findings, String severity) {
        return findings.stream().filter(f -> f.severity().equals(severity)).count();
    }

    private Map<String, Long> severityCounts(List<Finding> findings) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String severity : List.of("critical", "high", "medium", "low")) {
            counts.put(severity, countSeverity(findings, severity));
        }
        return counts;
    }

    private Map<String, Long> categoryCounts(List<Finding> findings) {
        return findings.stream().collect(Collectors.groupingBy(
                Finding::category, LinkedHashMap::new, Collectors.counting()));
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("could not serialize review data", e);
        }
    }

    private <T> T readJson(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalStateException("could not read stored review data", e);
        }
    }
}
