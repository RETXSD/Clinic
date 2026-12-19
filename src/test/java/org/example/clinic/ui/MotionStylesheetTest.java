package org.example.clinic.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class MotionStylesheetTest {
    private static final Pattern DURATION_TOKEN = Pattern.compile("(?m)--(dur-[\\w-]+)\\s*:\\s*([\\d.]+)(ms|s)");
    private static final Pattern MOTION_DECLARATION = Pattern.compile("(?im)\\b(?:transition|animation)(?:-duration)?\\s*:\\s*([^;{}]+);");
    private static final Pattern TIME = Pattern.compile("([\\d.]+)(ms|s)\\b");
    private static final Pattern TOKEN_REFERENCE = Pattern.compile("var\\(--(dur-[\\w-]+)\\)");

    @Test
    void everyMotionDurationIsAtMost320MillisecondsAndReducedMotionIsSupported() throws IOException {
        String css = Files.readString(
                Path.of("src", "main", "resources", "static", "css", "clinic.css"),
                StandardCharsets.UTF_8);
        assertThat(css).contains("@media (prefers-reduced-motion: reduce)");

        Map<String, Double> tokens = new HashMap<>();
        Matcher tokenMatcher = DURATION_TOKEN.matcher(css);
        while (tokenMatcher.find()) {
            double milliseconds = toMilliseconds(tokenMatcher.group(2), tokenMatcher.group(3));
            tokens.put(tokenMatcher.group(1), milliseconds);
            assertThat(milliseconds).as("--%s", tokenMatcher.group(1)).isLessThanOrEqualTo(320);
        }

        int declarationsChecked = 0;
        Matcher declarations = MOTION_DECLARATION.matcher(css);
        while (declarations.find()) {
            declarationsChecked++;
            String declaration = declarations.group(1);

            Matcher references = TOKEN_REFERENCE.matcher(declaration);
            while (references.find()) {
                String token = references.group(1);
                assertThat(tokens).as("duration token in %s", declaration).containsKey(token);
                assertThat(tokens.get(token)).as("%s in %s", token, declaration).isLessThanOrEqualTo(320);
            }

            Matcher times = TIME.matcher(declaration);
            while (times.find()) {
                double milliseconds = toMilliseconds(times.group(1), times.group(2));
                assertThat(milliseconds).as("duration in %s", declaration).isLessThanOrEqualTo(320);
            }
        }
        assertThat(declarationsChecked).isPositive();
    }

    private static double toMilliseconds(String value, String unit) {
        double amount = Double.parseDouble(value);
        return unit.equalsIgnoreCase("s") ? amount * 1000 : amount;
    }
}
