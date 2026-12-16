package com.chaaru.codereview.service;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Heuristic language detection for java / python / javascript / typescript / sql.
 * Each language scores points for characteristic keywords and syntax; the
 * highest score wins. Ties resolve in a fixed order so results are stable.
 */
@Component
public class LanguageDetector {

    private static final Map<String, Pattern[]> SIGNALS = Map.of(
            "java", new Pattern[]{
                    Pattern.compile("\\bpublic\\s+(class|static|void|interface|enum)\\b"),
                    Pattern.compile("\\bSystem\\.out\\.print"),
                    Pattern.compile("\\bimport\\s+java\\."),
                    Pattern.compile("\\b(String|int|boolean|void)\\s+\\w+\\s*[;=)]"),
                    Pattern.compile("@(Override|Autowired|Service|RestController)\\b")},
            "python", new Pattern[]{
                    Pattern.compile("(?m)^\\s*def\\s+\\w+\\s*\\("),
                    Pattern.compile("(?m)^\\s*(from\\s+\\w+\\s+)?import\\s+\\w+\\s*$"),
                    Pattern.compile("\\bprint\\s*\\("),
                    Pattern.compile("(?m)^\\s*(elif|except|with)\\b.*:"),
                    Pattern.compile("\\bself\\b")},
            "typescript", new Pattern[]{
                    Pattern.compile("\\binterface\\s+\\w+\\s*\\{"),
                    Pattern.compile(":\\s*(string|number|boolean|void|Promise<)"),
                    Pattern.compile("\\benum\\s+\\w+\\s*\\{"),
                    Pattern.compile("\\b(private|readonly)\\s+\\w+")},
            "javascript", new Pattern[]{
                    Pattern.compile("\\b(const|let|var)\\s+\\w+\\s*="),
                    Pattern.compile("=>\\s*\\{?"),
                    Pattern.compile("\\bconsole\\.log\\s*\\("),
                    Pattern.compile("\\bfunction\\s+\\w+\\s*\\("),
                    Pattern.compile("\\brequire\\s*\\(|\\bmodule\\.exports\\b")},
            "sql", new Pattern[]{
                    Pattern.compile("(?i)\\bSELECT\\b.+\\bFROM\\b"),
                    Pattern.compile("(?i)\\b(INSERT\\s+INTO|UPDATE\\s+\\w+\\s+SET|DELETE\\s+FROM|CREATE\\s+TABLE)\\b"),
                    Pattern.compile("(?i)\\b(GROUP\\s+BY|ORDER\\s+BY|INNER\\s+JOIN|LEFT\\s+JOIN)\\b")});

    private static final String[] TIE_ORDER = {"java", "typescript", "python", "javascript", "sql"};

    public String detect(String code) {
        String best = "java";
        int bestScore = -1;
        for (String language : TIE_ORDER) {
            int score = 0;
            for (Pattern signal : SIGNALS.get(language)) {
                var matcher = signal.matcher(code);
                while (matcher.find()) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = language;
            }
        }
        return best;
    }

    /** Normalizes a user-supplied language, detecting it when auto/blank. */
    public String resolve(String requested, String code) {
        if (requested == null || requested.isBlank()
                || requested.equalsIgnoreCase("auto")) {
            return detect(code);
        }
        return requested.toLowerCase(Locale.ROOT);
    }

    /** Maps a file extension to a language, or null when unknown. */
    public String fromExtension(String filename) {
        if (filename == null) {
            return null;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".java")) return "java";
        if (lower.endsWith(".py")) return "python";
        if (lower.endsWith(".ts") || lower.endsWith(".tsx")) return "typescript";
        if (lower.endsWith(".js") || lower.endsWith(".jsx")) return "javascript";
        if (lower.endsWith(".sql")) return "sql";
        return null;
    }
}
