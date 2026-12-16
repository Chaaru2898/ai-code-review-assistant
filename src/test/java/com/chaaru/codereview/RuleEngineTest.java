package com.chaaru.codereview;

import static org.assertj.core.api.Assertions.assertThat;

import com.chaaru.codereview.model.Finding;
import com.chaaru.codereview.service.MetricsService;
import com.chaaru.codereview.service.RuleEngine;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleEngineTest {

    private final RuleEngine engine = new RuleEngine(new MetricsService());

    private List<String> ruleIds(String code, String language) {
        return engine.review(code, language).stream().map(Finding::ruleId).toList();
    }

    @Test
    void flagsHardcodedSecretAndSqlInjection() {
        String code = """
                public class Login {
                    private String password = "admin123";
                    void run(java.sql.Statement stmt, String name) throws Exception {
                        stmt.executeQuery("SELECT * FROM users WHERE name = '" + name + "'");
                    }
                }
                """;
        assertThat(ruleIds(code, "java"))
                .contains("hardcoded-secret", "sql-injection", "select-star");
    }

    @Test
    void parameterizedQueryAndEnvSecretAreClean() {
        String code = """
                public class Login {
                    // Reads the credential from the environment at runtime.
                    private final String password = System.getenv("DB_PASSWORD");
                    void run(java.sql.Connection conn, String name) throws Exception {
                        var ps = conn.prepareStatement("SELECT id, name FROM users WHERE name = ?");
                        ps.setString(1, name);
                        ps.executeQuery();
                    }
                }
                """;
        assertThat(ruleIds(code, "java"))
                .doesNotContain("hardcoded-secret", "sql-injection", "select-star");
    }

    @Test
    void flagsEmptyCatchGenericCatchAndStringEquality() {
        String code = """
                public class A {
                    boolean check(String name) {
                        try {
                            risky();
                        } catch (Exception e) {
                        }
                        return name == "admin";
                    }
                    void risky() {}
                }
                """;
        assertThat(ruleIds(code, "java"))
                .contains("empty-catch", "generic-catch", "string-equality");
    }

    @Test
    void flagsWeakCryptoEvalAndBareExcept() {
        assertThat(ruleIds("import hashlib\nh = hashlib.md5(data)\n", "python"))
                .contains("weak-crypto");
        assertThat(ruleIds("const x = eval(userInput);\n", "javascript"))
                .contains("eval-exec");
        assertThat(ruleIds("try:\n    risky()\nexcept:\n    pass\n", "python"))
                .contains("bare-except");
    }

    @Test
    void flagsMaintainabilityAndPerformanceIssues() {
        String code = """
                import java.util.*;
                public class B {
                    public int counter;
                    // TODO: clean this up
                    void run() throws Exception {
                        System.out.println("debug");
                        Thread.sleep(1000);
                        if (counter > 86400) {
                            System.out.println("big");
                        }
                    }
                }
                """;
        assertThat(ruleIds(code, "java")).contains(
                "wildcard-import", "mutable-public-field", "todo-fixme",
                "debug-output", "thread-sleep", "magic-number");
    }

    @Test
    void flagsQueryInsideLoop() {
        String code = """
                public class C {
                    void run(java.util.List<Long> ids) {
                        for (Long id : ids) {
                            repository.findById(id);
                        }
                    }
                }
                """;
        assertThat(ruleIds(code, "java")).contains("query-in-loop");
    }

    @Test
    void cleanCodeScoresHighAndFlawedCodeScoresLow() {
        String clean = """
                public class Greeter {
                    // Returns a friendly greeting for the given name.
                    public String greet(String name) {
                        if (name == null || name.isBlank()) {
                            return "Hello, guest";
                        }
                        return "Hello, " + name.strip();
                    }
                }
                """;
        List<Finding> cleanFindings = engine.review(clean, "java");
        assertThat(engine.score(cleanFindings)).isGreaterThanOrEqualTo(90);
        assertThat(engine.grade(engine.score(cleanFindings))).isEqualTo("A");

        String flawed = """
                public class Bad {
                    private String apiKey = "sk-live-123456";
                    void run() {
                        System.out.println("x");
                        try { risky(); } catch (Exception e) {}
                    }
                    void risky() {}
                }
                """;
        List<Finding> flawedFindings = engine.review(flawed, "java");
        assertThat(engine.score(flawedFindings))
                .isLessThan(engine.score(cleanFindings) - 20);
    }

    @Test
    void findingsAreSortedBySeverityWithLineNumbers() {
        String code = "System.out.println(\"x\");\nString password = \"secret123\";\n";
        List<Finding> findings = engine.review(code, "java");
        assertThat(findings).isNotEmpty();
        assertThat(findings.get(0).severity()).isEqualTo("critical");
        assertThat(findings.get(0).line()).isEqualTo(2);
        assertThat(findings.get(0).suggestion()).isNotBlank();
    }
}
