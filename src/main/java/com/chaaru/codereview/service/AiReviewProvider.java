package com.chaaru.codereview.service;

import com.chaaru.codereview.model.Finding;
import java.util.List;
import java.util.Optional;

/**
 * Optional AI review provider. Implementations return a short written summary
 * of the review, or empty when no provider is configured or the call fails.
 * The rule-based findings are always produced locally; the provider only
 * adds narrative on top, and the response discloses which mode ran.
 */
public interface AiReviewProvider {

    Optional<String> summarize(String title, String language, String code,
                               List<Finding> findings, int score);
}
