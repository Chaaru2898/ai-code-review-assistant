package com.chaaru.codereview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.chaaru.codereview.dto.Dtos.ReviewResponse;
import com.chaaru.codereview.repository.ReviewRepository;
import com.chaaru.codereview.service.AiReviewProvider;
import com.chaaru.codereview.service.LanguageDetector;
import com.chaaru.codereview.service.MetricsService;
import com.chaaru.codereview.service.ReviewService;
import com.chaaru.codereview.service.RuleEngine;
import com.chaaru.codereview.service.TestSuggestionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

/**
 * The review mode must disclose honestly whether an AI provider actually ran:
 * ai-assisted only when the provider returns a summary, offline-rules otherwise.
 */
class AiProviderModeTest {

    private ReviewService serviceWith(AiReviewProvider provider) {
        ReviewRepository repository = mock(ReviewRepository.class);
        Mockito.when(repository.save(ArgumentMatchers.any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        MetricsService metrics = new MetricsService();
        return new ReviewService(repository, new RuleEngine(metrics), metrics,
                new LanguageDetector(), new TestSuggestionService(metrics),
                provider, new ObjectMapper());
    }

    private static final String CODE =
            "public class A {\n    public int one() { return 1; }\n}\n";

    @Test
    void aiAssistedModeWhenProviderReturnsSummary() {
        ReviewService service = serviceWith(
                (title, language, code, findings, score) ->
                        Optional.of("Solid small class; add tests next."));
        ReviewResponse response = service.createReview("A", "java", CODE);
        assertThat(response.reviewMode()).isEqualTo("ai-assisted");
        assertThat(response.aiSummary()).contains("Solid small class");
    }

    @Test
    void offlineModeWhenProviderReturnsEmpty() {
        ReviewService service = serviceWith(
                (title, language, code, findings, score) -> Optional.empty());
        ReviewResponse response = service.createReview("A", "java", CODE);
        assertThat(response.reviewMode()).isEqualTo("offline-rules");
        assertThat(response.aiSummary()).isNull();
        assertThat(response.findings()).isNotNull();
    }
}
