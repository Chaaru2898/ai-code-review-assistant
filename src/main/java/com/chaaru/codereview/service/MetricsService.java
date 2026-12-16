package com.chaaru.codereview.service;

import com.chaaru.codereview.dto.Dtos.Metrics;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Lightweight complexity metrics estimated from the source text:
 * line counts, method/function count and longest method, a cyclomatic
 * complexity estimate (1 + decision points), and maximum nesting depth.
 * These are estimates for review feedback, not compiler-grade analysis.
 */
@Component
public class MetricsService {

    private static final Pattern DECISION = Pattern.compile(
            "\\b(if|for|while|case|catch)\\b|&&|\\|\\||\\?[^:?]*:");
    private static final Pattern JAVA_METHOD = Pattern.compile(
            "^\\s*(public|private|protected)\\s+(static\\s+)?[\\w<>\\[\\], ?]+\\s+(\\w+)\\s*\\([^)]*\\)\\s*(throws[^{]+)?\\{?\\s*$");
    private static final Pattern PY_FUNCTION = Pattern.compile("^\\s*def\\s+(\\w+)\\s*\\(");
    private static final Pattern JS_FUNCTION = Pattern.compile(
            "^\\s*(export\\s+)?(async\\s+)?function\\s+(\\w+)\\s*\\(|^\\s*(const|let)\\s+(\\w+)\\s*=\\s*(async\\s*)?\\([^)]*\\)\\s*=>");

    public record MethodSpan(String name, int startLine, int endLine) {
        public int length() {
            return endLine - startLine + 1;
        }
    }

    public Metrics analyze(String code, String language) {
        String[] lines = code.split("\n", -1);
        int codeLines = 0;
        int commentLines = 0;
        int longestLine = 0;
        int decisions = 0;
        boolean inBlockComment = false;

        for (String raw : lines) {
            String line = raw.strip();
            longestLine = Math.max(longestLine, raw.length());
            if (inBlockComment) {
                commentLines++;
                if (line.contains("*/")) {
                    inBlockComment = false;
                }
                continue;
            }
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("//") || line.startsWith("#") || line.startsWith("--")
                    || line.startsWith("*")) {
                commentLines++;
                continue;
            }
            if (line.startsWith("/*")) {
                commentLines++;
                if (!line.contains("*/")) {
                    inBlockComment = true;
                }
                continue;
            }
            codeLines++;
            var matcher = DECISION.matcher(line);
            while (matcher.find()) {
                decisions++;
            }
        }

        List<MethodSpan> methods = methodSpans(lines, language);
        int longestMethod = methods.stream().mapToInt(MethodSpan::length).max().orElse(0);
        int complexity = 1 + decisions;
        int nesting = maxNesting(lines, language);

        return new Metrics(lines.length, codeLines, commentLines, methods.size(),
                longestMethod, complexity, nesting, longestLine,
                complexityRating(complexity, methods.size()));
    }

    public List<MethodSpan> methodSpans(String[] lines, String language) {
        List<MethodSpan> spans = new ArrayList<>();
        if ("python".equals(language)) {
            for (int i = 0; i < lines.length; i++) {
                var m = PY_FUNCTION.matcher(lines[i]);
                if (m.find()) {
                    int indent = indentOf(lines[i]);
                    int end = i;
                    for (int j = i + 1; j < lines.length; j++) {
                        if (!lines[j].isBlank() && indentOf(lines[j]) <= indent) {
                            break;
                        }
                        end = j;
                    }
                    spans.add(new MethodSpan(m.group(1), i + 1, end + 1));
                }
            }
            return spans;
        }
        Pattern pattern = ("javascript".equals(language) || "typescript".equals(language))
                ? JS_FUNCTION : JAVA_METHOD;
        for (int i = 0; i < lines.length; i++) {
            var m = pattern.matcher(lines[i]);
            if (m.find()) {
                String name = firstNonNull(m);
                int end = braceBlockEnd(lines, i);
                spans.add(new MethodSpan(name, i + 1, end + 1));
            }
        }
        return spans;
    }

    private String firstNonNull(java.util.regex.Matcher m) {
        for (int g = m.groupCount(); g >= 1; g--) {
            if (m.group(g) != null && m.group(g).matches("\\w+")) {
                return m.group(g);
            }
        }
        return "method";
    }

    /** Line index where the brace block starting near {@code start} closes. */
    private int braceBlockEnd(String[] lines, int start) {
        int depth = 0;
        boolean opened = false;
        for (int i = start; i < lines.length; i++) {
            for (char c : lines[i].toCharArray()) {
                if (c == '{') {
                    depth++;
                    opened = true;
                } else if (c == '}') {
                    depth--;
                }
            }
            if (opened && depth <= 0) {
                return i;
            }
            if (!opened && i > start + 2) {
                return start;
            }
        }
        return lines.length - 1;
    }

    public int maxNesting(String[] lines, String language) {
        int max = 0;
        if ("python".equals(language)) {
            for (String line : lines) {
                if (!line.isBlank()) {
                    max = Math.max(max, indentOf(line) / 4);
                }
            }
            return max;
        }
        int depth = 0;
        for (String line : lines) {
            String stripped = stripStrings(line);
            for (char c : stripped.toCharArray()) {
                if (c == '{') {
                    depth++;
                    max = Math.max(max, depth);
                } else if (c == '}') {
                    depth = Math.max(0, depth - 1);
                }
            }
        }
        return max;
    }

    static int indentOf(String line) {
        int n = 0;
        for (char c : line.toCharArray()) {
            if (c == ' ') {
                n++;
            } else if (c == '\t') {
                n += 4;
            } else {
                break;
            }
        }
        return n;
    }

    /** Removes string literal contents so braces inside strings do not count. */
    static String stripStrings(String line) {
        return line.replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"")
                .replaceAll("'(\\\\.|[^'\\\\])*'", "''");
    }

    private String complexityRating(int complexity, int methodCount) {
        int perMethod = methodCount == 0 ? complexity
                : (int) Math.ceil((double) complexity / methodCount);
        if (perMethod <= 5) return "low";
        if (perMethod <= 10) return "moderate";
        if (perMethod <= 20) return "high";
        return "very high";
    }
}
