package org.example.clinic.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateConventionsTest {
    private static final Set<String> STANDALONE_PAGES = Set.of(
            "error/400.html",
            "error/403.html",
            "error/404.html",
            "error/500.html",
            "layout/base.html",
            "patient/fragments/slot-table.html",
            "patient/fragments/sandbox-payment-notice.html");
    private static final Set<String> PARTIAL_TEMPLATES = Set.of(
            "patient/fragments/slot-table.html",
            "patient/fragments/sandbox-payment-notice.html");
    private static final Set<String> RESTYLED_PAGES = Set.of(
            "patient/dashboard.html",
            "patient/book-appointment.html",
            "patient/appointments.html",
            "patient/records.html",
            "patient/prescriptions.html",
            "patient/transactions.html",
            "patient/notifications.html",
            "patient/profile.html",
            "patient/assistant.html",
            "patient/reschedule-appointment.html",
            "admin/dashboard.html",
            "admin/users.html",
            "admin/doctors.html",
            "admin/doctor-schedules.html",
            "admin/doctor-time-off.html",
            "admin/medicines.html",
            "admin/services.html",
            "admin/service-edit.html",
            "doctor/dashboard.html",
            "doctor/appointments.html",
            "doctor/record-form.html",
            "doctor/records.html",
            "doctor/profile.html",
            "receptionist/dashboard.html",
            "receptionist/appointments.html",
            "receptionist/appointment-detail.html",
            "receptionist/queue.html",
            "receptionist/prescriptions.html",
            "receptionist/transactions.html",
            "receptionist/profile.html",
            "auth/login.html",
            "auth/register.html",
            "error/400.html",
            "error/403.html",
            "error/404.html",
            "error/500.html");
    private static final Set<String> RESTYLED_TEMPLATES = Set.of(
            "patient/fragments/slot-table.html");
    private static final Set<String> LEGACY_CLASSES = Set.of(
            "page-content", "form-group", "form-label", "form-control", "table-wrapper",
            "grid-2", "grid-3", "grid-4", "stats-grid", "stat-icon", "btn-outline",
            "btn-full", "empty-state-icon");
    private static final Pattern INLINE_EVENT = Pattern.compile("(?i)\\s+on[a-z]+\\s*=");
    private static final Pattern INLINE_STYLE = Pattern.compile("(?i)\\sstyle\\s*=");
    private static final Pattern SCRIPT_TAG = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script\\s*>");
    private static final Pattern SCRIPT_SRC = Pattern.compile("(?i)\\bsrc\\s*=");
    private static final Pattern CLASS_ATTRIBUTE = Pattern.compile("(?is)\\bclass\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern LINE_AWESOME = Pattern.compile("(?i)(?:^|\\s)(?:la|las|lab)(?:\\s|$)|(?:^|\\s)la-[a-z0-9-]+");
    private static final Pattern LEGACY_INLINE_CLASS = Pattern.compile("legacy-inline-\\d+");
    private static final Pattern H1 = Pattern.compile("(?i)<h1\\b");
    private static final Pattern HEADING = Pattern.compile("(?i)<h([1-6])\\b");
    private static final Pattern IMAGE = Pattern.compile("(?is)<img\\b([^>]*)>");
    private static final Pattern CONTROL = Pattern.compile("(?is)<(input|select|textarea)\\b([^>]*)>");
    private static final Pattern ATTRIBUTE_ID = Pattern.compile("(?i)(?:^|\\s)(?:id|th:id)\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern HIDDEN_INPUT = Pattern.compile("(?i)\\btype\\s*=\\s*\"hidden\"");
    private static final Pattern ACCESSIBLE_NAME = Pattern.compile("(?i)(?:\\baria-label\\s*=|\\bth:aria-label\\s*=|\\bth:attr\\s*=\\s*\"[^\"]*aria-label)");
    private static final Pattern IMAGE_ALT = Pattern.compile("(?i)\\balt\\s*=");

    @Test
    void templatesUseTheSharedShellWithoutInlineBehaviorOrLineAwesome() throws IOException {
        Path templates = Path.of("src", "main", "resources", "templates");
        List<Path> pages;
        try (Stream<Path> files = Files.walk(templates)) {
            pages = files.filter(path -> path.toString().endsWith(".html")).toList();
        }

        assertThat(pages).isNotEmpty();
        assertThat(Files.readString(templates.resolve("layout").resolve("base.html"), StandardCharsets.UTF_8))
                .contains("class=\"skip-link\"", "href=\"#main\"");
        for (Path page : pages) {
            String relative = templates.relativize(page).toString().replace('\\', '/');
            String html = Files.readString(page, StandardCharsets.UTF_8);

            if (!PARTIAL_TEMPLATES.contains(relative)) {
                assertThat(html).as("document language in %s", relative).contains("<html lang=\"en\"");
            }

            assertThat(html).as("removed shell fragment in %s", relative)
                    .doesNotContain("layout/base :: sidebar", "layout/base :: topbar");
            assertThat(INLINE_EVENT.matcher(html).find()).as("inline event handler in %s", relative).isFalse();
            assertThat(INLINE_STYLE.matcher(html).find()).as("inline style attribute in %s", relative).isFalse();

            if (!relative.equals("layout/base.html") && !PARTIAL_TEMPLATES.contains(relative)) {
                assertThat(html).as("main landmark in %s", relative).contains("<main id=\"main\"");
            }

            Matcher classes = CLASS_ATTRIBUTE.matcher(html);
            while (classes.find()) {
                assertThat(LINE_AWESOME.matcher(classes.group(1)).find())
                        .as("Line Awesome class in %s: %s", relative, classes.group(1))
                        .isFalse();
                if (RESTYLED_PAGES.contains(relative) || RESTYLED_TEMPLATES.contains(relative)) {
                    for (String className : classes.group(1).trim().split("\\s+")) {
                        assertThat(LEGACY_CLASSES).as("legacy class in %s: %s", relative, className)
                                .doesNotContain(className);
                        assertThat(LEGACY_INLINE_CLASS.matcher(className).matches())
                                .as("temporary inline-style class in %s: %s", relative, className)
                                .isFalse();
                    }
                }
            }

            Matcher scripts = SCRIPT_TAG.matcher(html);
            while (scripts.find()) {
                assertThat(SCRIPT_SRC.matcher(scripts.group(1)).find())
                        .as("inline script block in %s", relative)
                        .isTrue();
                assertThat(scripts.group(2).trim()).as("script body must be external in %s", relative).isEmpty();
            }

            if (!STANDALONE_PAGES.contains(relative)) {
                assertThat(html).as("shared role navigation in %s", relative)
                        .contains("layout/base :: nav");
            }

            if (RESTYLED_PAGES.contains(relative)) {
                assertThat(H1.matcher(html).results().count()).as("one page heading in %s", relative).isEqualTo(1);
                Matcher headings = HEADING.matcher(html);
                int previousLevel = 0;
                boolean firstHeading = true;
                while (headings.find()) {
                    int level = Integer.parseInt(headings.group(1));
                    if (firstHeading) {
                        assertThat(level).as("first heading level in %s", relative).isEqualTo(1);
                        firstHeading = false;
                    } else {
                        assertThat(level).as("heading level after h%s in %s", previousLevel, relative)
                                .isLessThanOrEqualTo(previousLevel + 1);
                    }
                    previousLevel = level;
                }
                Matcher images = IMAGE.matcher(html);
                while (images.find()) {
                    assertThat(IMAGE_ALT.matcher(images.group(1)).find())
                            .as("image alt text in %s", relative).isTrue();
                }
            }

            if (RESTYLED_PAGES.contains(relative) || RESTYLED_TEMPLATES.contains(relative)) {
                assertFormControlsAreLabelled(relative, html);
            }
        }
    }

    private static void assertFormControlsAreLabelled(String relative, String html) {
        Matcher controls = CONTROL.matcher(html);
        while (controls.find()) {
            String attributes = controls.group(2);
            if (controls.group(1).equalsIgnoreCase("input") && HIDDEN_INPUT.matcher(attributes).find()) {
                continue;
            }
            Matcher idMatcher = ATTRIBUTE_ID.matcher(attributes);
            String id = idMatcher.find() ? idMatcher.group(1) : null;
            boolean labelledByFor = id != null && labelForIdExists(html, id);
            assertThat(ACCESSIBLE_NAME.matcher(attributes).find() || labelledByFor)
                    .as("label or accessible name for control in %s: <%s %s>", relative, controls.group(1), attributes)
                    .isTrue();
        }
    }

    private static boolean labelForIdExists(String html, String id) {
        Pattern pattern = Pattern.compile("(?is)<label\\b[^>]*\\b(?:for|th:for)\\s*=\\s*\"" + Pattern.quote(id) + "\"");
        return pattern.matcher(html).find();
    }
}
