package com.chaaru.codereview;

import static org.assertj.core.api.Assertions.assertThat;

import com.chaaru.codereview.dto.Dtos.Metrics;
import com.chaaru.codereview.service.LanguageDetector;
import com.chaaru.codereview.service.MetricsService;
import org.junit.jupiter.api.Test;

class LanguageAndMetricsTest {

    private final LanguageDetector detector = new LanguageDetector();
    private final MetricsService metrics = new MetricsService();

    @Test
    void detectsEachLanguage() {
        assertThat(detector.detect("""
                public class A {
                    public static void main(String[] args) {
                        System.out.println("hi");
                    }
                }
                """)).isEqualTo("java");
        assertThat(detector.detect("""
                def greet(name):
                    print(f"hello {name}")
                    return name
                """)).isEqualTo("python");
        assertThat(detector.detect("""
                const add = (a, b) => { return a + b; };
                console.log(add(1, 2));
                """)).isEqualTo("javascript");
        assertThat(detector.detect("""
                interface User { name: string; age: number; }
                const label: string = "user";
                """)).isEqualTo("typescript");
        assertThat(detector.detect(
                "SELECT id, name FROM users WHERE age > 18 ORDER BY name;"))
                .isEqualTo("sql");
    }

    @Test
    void resolveHonorsExplicitLanguageAndExtension() {
        assertThat(detector.resolve("python", "public class A {}")).isEqualTo("python");
        assertThat(detector.resolve("auto", "def f():\n    pass\n")).isEqualTo("python");
        assertThat(detector.fromExtension("Main.java")).isEqualTo("java");
        assertThat(detector.fromExtension("app.ts")).isEqualTo("typescript");
        assertThat(detector.fromExtension("notes.txt")).isNull();
    }

    @Test
    void metricsCountLinesMethodsAndComplexity() {
        String code = """
                public class Calc {
                    // Adds two numbers.
                    public int add(int a, int b) {
                        if (a > 0 && b > 0) {
                            return a + b;
                        }
                        return 0;
                    }
                    public int sub(int a, int b) {
                        return a - b;
                    }
                }
                """;
        Metrics m = metrics.analyze(code, "java");
        assertThat(m.totalLines()).isGreaterThanOrEqualTo(11);
        assertThat(m.commentLines()).isEqualTo(1);
        assertThat(m.methodCount()).isEqualTo(2);
        assertThat(m.cyclomaticComplexity()).isGreaterThanOrEqualTo(3);
        assertThat(m.maxNestingDepth()).isGreaterThanOrEqualTo(2);
        assertThat(m.complexityRating()).isEqualTo("low");
    }
}
