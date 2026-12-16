package com.chaaru.codereview.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "reviews")
public class ReviewEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;
    private String language;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String code;

    private int score;
    private String grade;

    @Column(columnDefinition = "TEXT")
    private String summary;

    /** offline-rules or ai-assisted, whichever actually ran. */
    private String reviewMode;

    @Column(columnDefinition = "TEXT")
    private String aiSummary;

    private int totalLines;
    private int codeLines;
    private int methodCount;
    private int cyclomaticComplexity;
    private int maxNestingDepth;
    private int findingCount;
    private int criticalCount;
    private int highCount;

    /** Findings serialized as JSON; portable across H2 and PostgreSQL. */
    @Column(columnDefinition = "TEXT")
    private String findingsJson;

    /** Suggested test cases serialized as a JSON string array. */
    @Column(columnDefinition = "TEXT")
    private String testSuggestionsJson;

    private Instant createdAt;

    protected ReviewEntity() {
    }

    public ReviewEntity(String title, String language, String code) {
        this.title = title;
        this.language = language;
        this.code = code;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getLanguage() { return language; }
    public String getCode() { return code; }
    public int getScore() { return score; }
    public void setScore(int score) { this.score = score; }
    public String getGrade() { return grade; }
    public void setGrade(String grade) { this.grade = grade; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getReviewMode() { return reviewMode; }
    public void setReviewMode(String reviewMode) { this.reviewMode = reviewMode; }
    public String getAiSummary() { return aiSummary; }
    public void setAiSummary(String aiSummary) { this.aiSummary = aiSummary; }
    public int getTotalLines() { return totalLines; }
    public void setTotalLines(int totalLines) { this.totalLines = totalLines; }
    public int getCodeLines() { return codeLines; }
    public void setCodeLines(int codeLines) { this.codeLines = codeLines; }
    public int getMethodCount() { return methodCount; }
    public void setMethodCount(int methodCount) { this.methodCount = methodCount; }
    public int getCyclomaticComplexity() { return cyclomaticComplexity; }
    public void setCyclomaticComplexity(int cyclomaticComplexity) { this.cyclomaticComplexity = cyclomaticComplexity; }
    public int getMaxNestingDepth() { return maxNestingDepth; }
    public void setMaxNestingDepth(int maxNestingDepth) { this.maxNestingDepth = maxNestingDepth; }
    public int getFindingCount() { return findingCount; }
    public void setFindingCount(int findingCount) { this.findingCount = findingCount; }
    public int getCriticalCount() { return criticalCount; }
    public void setCriticalCount(int criticalCount) { this.criticalCount = criticalCount; }
    public int getHighCount() { return highCount; }
    public void setHighCount(int highCount) { this.highCount = highCount; }
    public String getFindingsJson() { return findingsJson; }
    public void setFindingsJson(String findingsJson) { this.findingsJson = findingsJson; }
    public String getTestSuggestionsJson() { return testSuggestionsJson; }
    public void setTestSuggestionsJson(String testSuggestionsJson) { this.testSuggestionsJson = testSuggestionsJson; }
    public Instant getCreatedAt() { return createdAt; }
}
