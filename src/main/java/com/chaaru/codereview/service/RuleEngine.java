package com.chaaru.codereview.service;

import com.chaaru.codereview.dto.Dtos.Metrics;
import com.chaaru.codereview.model.Finding;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Offline review engine: a rule-based static analyzer that needs no API key
 * and makes no network calls. Each rule checks one well-known defect or risk
 * pattern and reports severity, category, line, explanation, and a concrete
 * fix. Rules are intentionally conservative to keep false positives low.
 */
@Component
public class RuleEngine {

    private static final int MAX_PER_RULE = 10;

    private final MetricsService metricsService;

    public RuleEngine(MetricsService metricsService) {
        this.metricsService = metricsService;
    }

    private record Rule(String id, String severity, String category, String title,
                        Pattern pattern, String message, String suggestion,
                        List<String> languages) {
        boolean appliesTo(String language) {
            return languages.isEmpty() || languages.contains(language);
        }
    }

    private static final List<Rule> LINE_RULES = List.of(
            new Rule("hardcoded-secret", "critical", "security", "Hardcoded secret in source code",
                    Pattern.compile("(?i)\\b(password|passwd|secret|api[_-]?key|access[_-]?token|private[_-]?key)\\b\\s*[:=]\\s*[\"'][^\"'\\s]{3,}[\"']"),
                    "A credential appears to be written directly in the source. Anyone with repo access gets the secret, and rotating it requires a code change.",
                    "Move the value to an environment variable or secret manager, read it at runtime, and rotate the exposed credential.",
                    List.of()),
            new Rule("sql-injection", "critical", "security", "SQL built by string concatenation",
                    Pattern.compile("(?i)(executeQuery|executeUpdate|execute|query|prepareStatement)\\s*\\([^)]*\\+|\"\\s*(SELECT|INSERT|UPDATE|DELETE)\\b[^\"]*\"\\s*\\+|\\+\\s*\"[^\"]*\\b(WHERE|VALUES|SET)\\b"),
                    "User input concatenated into SQL lets an attacker change the query itself (SQL injection).",
                    "Use parameterized queries / prepared statements with ? placeholders and bind values instead of concatenating strings.",
                    List.of()),
            new Rule("eval-exec", "critical", "security", "Dynamic code execution (eval/exec)",
                    Pattern.compile("\\b(eval|exec)\\s*\\(|new\\s+Function\\s*\\("),
                    "eval/exec runs arbitrary text as code. If any part of the input is user-controlled, this is remote code execution.",
                    "Replace dynamic evaluation with a parser, a lookup table, or explicit branching on allowed values.",
                    List.of("python", "javascript", "typescript")),
            new Rule("weak-crypto", "high", "security", "Weak cryptographic algorithm",
                    Pattern.compile("(?i)MessageDigest\\.getInstance\\(\\s*\"(MD5|SHA-?1)\"|Cipher\\.getInstance\\(\\s*\"DES|hashlib\\.(md5|sha1)\\s*\\(|createHash\\(\\s*['\"](md5|sha1)['\"]"),
                    "MD5, SHA-1 and DES are broken for security purposes: collisions and brute force are practical.",
                    "Use SHA-256+ for hashing, bcrypt/argon2 for passwords, and AES-GCM for encryption.",
                    List.of()),
            new Rule("insecure-random", "medium", "security", "Predictable random number generator",
                    Pattern.compile("new\\s+Random\\s*\\(|Math\\.random\\s*\\(|\\brandom\\.(random|randint|choice)\\s*\\("),
                    "java.util.Random / Math.random are predictable. They must not generate tokens, passwords, session ids, or reset codes.",
                    "Use SecureRandom (Java), crypto.randomBytes (Node), or the secrets module (Python) for anything security-sensitive.",
                    List.of()),
            new Rule("empty-catch", "high", "bug", "Empty catch block swallows the error",
                    Pattern.compile("catch\\s*\\([^)]*\\)\\s*\\{\\s*\\}|except[^:]*:\\s*(pass|\\.\\.\\.)\\s*$"),
                    "An empty catch/except hides failures completely, so bugs surface later as wrong data instead of a clear error.",
                    "Log the exception with context, then handle it, wrap it, or rethrow. Never swallow it silently.",
                    List.of()),
            new Rule("bare-except", "high", "bug", "Bare except catches everything",
                    Pattern.compile("^\\s*except\\s*:"),
                    "A bare except also catches KeyboardInterrupt and SystemExit, and hides programming errors like typos.",
                    "Catch the specific exception types you expect, e.g. except (ValueError, KeyError) as e:.",
                    List.of("python")),
            new Rule("generic-catch", "medium", "bug", "Catching generic Exception/Throwable",
                    Pattern.compile("catch\\s*\\(\\s*(Exception|Throwable)\\b"),
                    "Catching Exception/Throwable also traps programming errors (NullPointerException, OutOfMemoryError paths) and makes failures hard to diagnose.",
                    "Catch the specific checked exceptions this code can throw, and let unexpected errors propagate.",
                    List.of("java")),
            new Rule("print-stack-trace", "medium", "bug", "printStackTrace instead of logging",
                    Pattern.compile("\\.printStackTrace\\s*\\("),
                    "printStackTrace writes to stderr with no severity, timestamp, or context, and is usually lost in production.",
                    "Use a logger (SLF4J) with an appropriate level and include the operation context.",
                    List.of("java")),
            new Rule("string-equality", "high", "bug", "String compared with == instead of equals",
                    Pattern.compile("==\\s*\"|\"\\s*==|!=\\s*\"|\"\\s*!="),
                    "In Java, == on strings compares object references, not text. It can pass in tests (interned literals) and fail in production.",
                    "Compare text with equals(), or Objects.equals(a, b) when either side may be null.",
                    List.of("java")),
            new Rule("return-null", "medium", "bug", "Returning null invites NullPointerException",
                    Pattern.compile("\\breturn\\s+null\\s*;"),
                    "Callers must remember to null-check every result; one missed check becomes a NullPointerException far from the cause.",
                    "Return Optional<T>, an empty collection, or throw a domain exception with a clear message.",
                    List.of("java")),
            new Rule("resource-leak", "medium", "bug", "Resource opened without try-with-resources",
                    Pattern.compile("=\\s*new\\s+(FileInputStream|FileOutputStream|FileReader|FileWriter|BufferedReader|BufferedWriter|Socket)\\s*\\("),
                    "Streams, readers and sockets hold OS handles. Without guaranteed closing, repeated calls leak file descriptors.",
                    "Open the resource in a try-with-resources statement so it closes even when an exception is thrown.",
                    List.of("java")),
            new Rule("mutable-public-field", "medium", "maintainability", "Mutable public field",
                    Pattern.compile("^\\s*public\\s+(?!static\\s+final|final\\s|class|interface|enum|record)[\\w<>\\[\\]]+\\s+\\w+\\s*(=|;)"),
                    "A public mutable field lets any caller change internal state without validation, breaking encapsulation and invariants.",
                    "Make the field private and expose a getter, plus a setter only if mutation is truly needed.",
                    List.of("java")),
            new Rule("wildcard-import", "low", "maintainability", "Wildcard import",
                    Pattern.compile("^\\s*import\\s+[\\w.]+\\.\\*\\s*;|^\\s*from\\s+\\w+\\s+import\\s+\\*"),
                    "Wildcard imports hide where names come from and can break the build when a library adds a conflicting class.",
                    "Import each type explicitly; most IDEs can do this automatically (organize imports).",
                    List.of("java", "python")),
            new Rule("debug-output", "low", "maintainability", "Debug output left in production code",
                    Pattern.compile("System\\.(out|err)\\.print|console\\.(log|debug)\\s*\\("),
                    "Console output has no log level or structure, can leak data, and slows hot paths.",
                    "Remove it or replace it with a proper logger call at debug/info level.",
                    List.of()),
            new Rule("todo-fixme", "low", "maintainability", "Unresolved TODO/FIXME",
                    Pattern.compile("(?i)\\b(TODO|FIXME|XXX|HACK)\\b"),
                    "Leftover TODO/FIXME markers usually mean known unfinished work is shipping.",
                    "Finish the work, or convert the note into a tracked ticket and reference its id in the comment.",
                    List.of()),
            new Rule("thread-sleep", "medium", "performance", "Thread.sleep blocks a thread",
                    Pattern.compile("Thread\\.sleep\\s*\\(|time\\.sleep\\s*\\("),
                    "Sleeping ties up a thread that could serve other work and makes latency unpredictable under load.",
                    "Use a scheduler, a delay queue, or async waiting (CompletableFuture.delayedExecutor, asyncio.sleep).",
                    List.of()),
            new Rule("synchronized-block", "low", "performance", "Synchronized block may limit throughput",
                    Pattern.compile("\\bsynchronized\\s*(\\(|\\w)"),
                    "Synchronization serializes access. On a hot path it can become the bottleneck and hide contention bugs.",
                    "Shrink the critical section, use concurrent collections / atomics, or lock only the shared state that needs it.",
                    List.of("java")),
            new Rule("magic-number", "low", "maintainability", "Magic number in a comparison",
                    Pattern.compile("(==|!=|>=|<=|>|<)\\s*(\\d{3,})\\b"),
                    "A bare number in a condition forces readers to guess what it means and makes tuning error-prone.",
                    "Extract it into a named constant that explains the unit and purpose, e.g. MAX_RETRIES or TIMEOUT_MS.",
                    List.of()),
            new Rule("var-usage", "low", "maintainability", "var instead of let/const",
                    Pattern.compile("^\\s*var\\s+\\w+\\s*="),
                    "var is function-scoped and hoisted, which causes surprising bugs. Modern code uses block-scoped declarations.",
                    "Use const by default and let only when the value is reassigned.",
                    List.of("javascript", "typescript")),
            new Rule("select-star", "low", "performance", "SELECT * fetches unneeded columns",
                    Pattern.compile("(?i)\\bSELECT\\s+\\*\\s+FROM\\b"),
                    "SELECT * transfers columns nobody reads and breaks silently when the schema changes.",
                    "List the columns the code actually needs.",
                    List.of()),
            new Rule("delete-without-where", "high", "bug", "DELETE without WHERE",
                    Pattern.compile("(?i)\\bDELETE\\s+FROM\\s+\\w+\\s*(;|\"|')"),
                    "A DELETE with no WHERE removes every row in the table. This is a classic production data-loss bug.",
                    "Add a WHERE clause, and test destructive statements against a copy of the data first.",
                    List.of()));

    public List<Finding> review(String code, String language) {
        String[] lines = code.split("\n", -1);
        List<Finding> findings = new ArrayList<>();
        Map<String, Integer> perRule = new HashMap<>();

        for (Rule rule : LINE_RULES) {
            if (!rule.appliesTo(language)) {
                continue;
            }
            for (int i = 0; i < lines.length; i++) {
                if (perRule.getOrDefault(rule.id(), 0) >= MAX_PER_RULE) {
                    break;
                }
                if (rule.pattern().matcher(lines[i]).find()
                        && (!isCommentOnly(lines[i], language)
                            || rule.id().equals("todo-fixme"))) {
                    findings.add(new Finding(rule.id(), rule.severity(), rule.category(),
                            i + 1, rule.title(), rule.message(), rule.suggestion(),
                            snippet(lines[i])));
                    perRule.merge(rule.id(), 1, Integer::sum);
                }
            }
        }

        findings.addAll(structuralFindings(lines, language));
        findings.sort(Comparator.comparingInt(Finding::severityRank)
                .thenComparingInt(Finding::line));
        return findings;
    }

    /** Checks that need more than one line: length, nesting, loops, equality contract. */
    private List<Finding> structuralFindings(String[] lines, String language) {
        List<Finding> out = new ArrayList<>();
        Metrics metrics = metricsService.analyze(String.join("\n", lines), language);

        for (MetricsService.MethodSpan method : metricsService.methodSpans(lines, language)) {
            if (method.length() > 50) {
                out.add(new Finding("long-method", "medium", "maintainability",
                        method.startLine(), "Very long method: " + method.name(),
                        "This method is about " + method.length() + " lines. Long methods mix several responsibilities and are hard to test and review.",
                        "Extract cohesive blocks into small, well-named helper methods, each doing one thing.",
                        snippet(lines[method.startLine() - 1])));
            }
        }

        if (metrics.maxNestingDepth() >= 5) {
            out.add(new Finding("deep-nesting", "medium", "maintainability", 0,
                    "Deep nesting (depth " + metrics.maxNestingDepth() + ")",
                    "Nesting this deep makes every branch harder to reason about and is a common source of logic bugs.",
                    "Use guard clauses / early returns and extract inner blocks into helper methods to flatten the flow.",
                    ""));
        }

        if (metrics.longestLineLength() > 140) {
            int lineNo = 1;
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].length() > 140) {
                    lineNo = i + 1;
                    break;
                }
            }
            out.add(new Finding("long-line", "low", "maintainability", lineNo,
                    "Very long line (" + metrics.longestLineLength() + " characters)",
                    "Lines over ~140 characters force horizontal scrolling in review tools and hide trailing logic.",
                    "Wrap the expression or extract intermediate variables with clear names.",
                    snippet(lines[lineNo - 1])));
        }

        out.addAll(loopQueryFindings(lines));
        out.addAll(equalityContractFindings(lines, language));
        out.addAll(emptyCatchFindings(lines));

        if (metrics.codeLines() >= 30 && metrics.commentLines() == 0) {
            out.add(new Finding("no-comments", "low", "maintainability", 0,
                    "No comments or documentation",
                    "A snippet this size with zero comments leaves the next reader to reverse-engineer intent, especially around edge cases.",
                    "Add short comments for non-obvious decisions and a doc comment on public methods explaining contract and edge cases.",
                    ""));
        }
        return out;
    }

    /** Query / repository call inside a loop body: the classic N+1 pattern. */
    private List<Finding> loopQueryFindings(String[] lines) {
        List<Finding> out = new ArrayList<>();
        Pattern loopStart = Pattern.compile("^\\s*(for|while)\\b.*[{(]|^\\s*for\\b.*:\\s*$");
        Pattern queryCall = Pattern.compile(
                "(?i)\\.(query|executeQuery|executeUpdate|findBy\\w*|findAll|getById|fetch\\w*)\\s*\\(|repository\\.\\w+\\s*\\(");
        int loopUntilLine = -1;
        int loopDepth = -1;
        int depth = 0;
        for (int i = 0; i < lines.length; i++) {
            String stripped = MetricsService.stripStrings(lines[i]);
            if (loopStart.matcher(lines[i]).find() && loopUntilLine < i) {
                loopUntilLine = i + 25;
                loopDepth = depth;
            }
            if (i <= loopUntilLine && i > 0 && queryCall.matcher(lines[i]).find()
                    && !loopStart.matcher(lines[i]).find()) {
                out.add(new Finding("query-in-loop", "high", "performance", i + 1,
                        "Database query inside a loop (N+1 pattern)",
                        "Running one query per loop iteration turns a single round trip into N round trips; latency grows linearly with the data.",
                        "Fetch the data in one batch query (IN clause / JOIN / findAllById) before the loop, then look items up in memory.",
                        snippet(lines[i])));
                loopUntilLine = -1;
            }
            for (char c : stripped.toCharArray()) {
                if (c == '{') depth++;
                else if (c == '}') depth = Math.max(0, depth - 1);
            }
            if (loopDepth >= 0 && depth <= loopDepth && i > 0 && lines[i].contains("}")) {
                loopUntilLine = -1;
                loopDepth = -1;
            }
        }
        return out;
    }

    /** Empty catch blocks spanning multiple lines (single-line ones hit the line rule). */
    private List<Finding> emptyCatchFindings(String[] lines) {
        List<Finding> out = new ArrayList<>();
        String joined = String.join("\n", lines);
        var matcher = Pattern.compile(
                "catch\\s*\\([^)]*\\)\\s*\\{\\s*(//[^\\n]*)?\\s*\\}").matcher(joined);
        while (matcher.find()) {
            if (!matcher.group().contains("\n")) {
                continue; // already reported by the line rule
            }
            int line = (int) joined.substring(0, matcher.start()).chars()
                    .filter(c -> c == '\n').count() + 1;
            out.add(new Finding("empty-catch", "high", "bug", line,
                    "Empty catch block swallows the error",
                    "An empty catch hides failures completely, so bugs surface later as wrong data instead of a clear error.",
                    "Log the exception with context, then handle it, wrap it, or rethrow. Never swallow it silently.",
                    snippet(lines[line - 1])));
        }
        return out;
    }

    private List<Finding> equalityContractFindings(String[] lines, String language) {
        if (!"java".equals(language)) {
            return List.of();
        }
        String joined = String.join("\n", lines);
        boolean hasEquals = Pattern.compile("boolean\\s+equals\\s*\\(").matcher(joined).find();
        boolean hasHashCode = Pattern.compile("int\\s+hashCode\\s*\\(").matcher(joined).find();
        if (hasEquals && !hasHashCode) {
            return List.of(new Finding("equals-without-hashcode", "medium", "bug", 0,
                    "equals() overridden without hashCode()",
                    "Equal objects must have equal hash codes. Without hashCode, HashMap/HashSet lookups for equal objects will miss.",
                    "Override hashCode() using the same fields as equals(), or use Objects.hash(...).",
                    ""));
        }
        return List.of();
    }

    private boolean isCommentOnly(String line, String language) {
        String s = line.strip();
        return s.startsWith("//") || s.startsWith("#") || s.startsWith("*")
                || s.startsWith("--");
    }

    private String snippet(String line) {
        String s = line.strip();
        return s.length() > 120 ? s.substring(0, 117) + "..." : s;
    }

    /** 0-100 quality score; penalties have diminishing returns per severity. */
    public int score(List<Finding> findings) {
        Map<String, Integer> seen = new HashMap<>();
        double deduction = 0;
        for (Finding f : findings) {
            int n = seen.merge(f.severity(), 1, Integer::sum);
            double factor = n == 1 ? 1.0 : n == 2 ? 0.7 : n == 3 ? 0.5 : 0.3;
            deduction += f.penalty() * factor;
        }
        return (int) Math.max(0, Math.round(100 - deduction));
    }

    public String grade(int score) {
        if (score >= 90) return "A";
        if (score >= 80) return "B";
        if (score >= 70) return "C";
        if (score >= 60) return "D";
        return "F";
    }
}
