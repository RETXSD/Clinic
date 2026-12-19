package org.example.clinic.ui;

import jakarta.servlet.ServletContext;
import org.example.clinic.entity.Role;
import org.example.clinic.entity.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.TemplateSpec;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "clinic.payments.cleanup-initial-delay-ms=2147483647")
class NavFragmentRenderTest {
    private static final Pattern ANCHOR = Pattern.compile("(?is)<a\\b(?=[^>]*href=\"([^\"]+)\")[^>]*>");
    private static final Map<Role, List<String>> LINKS = Map.of(
            Role.ADMIN, List.of("/admin/dashboard", "/admin/users", "/admin/doctors", "/admin/medicines", "/admin/services", "/admin/payment-callbacks"),
            Role.RECEPTIONIST, List.of("/receptionist/dashboard", "/receptionist/appointments", "/receptionist/queue", "/receptionist/prescriptions", "/receptionist/transactions"),
            Role.DOCTOR, List.of("/doctor/dashboard", "/doctor/appointments", "/doctor/records"),
            Role.PATIENT, List.of("/patient/dashboard", "/patient/appointments/book", "/patient/appointments", "/patient/records", "/patient/prescriptions", "/patient/assistant", "/patient/transactions"));

    @Autowired
    private SpringTemplateEngine templateEngine;

    @Autowired
    private ServletContext servletContext;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rendersOnlyTheCurrentRolesNavigationWithRealActiveStateAndCsrf() {
        for (Map.Entry<Role, List<String>> entry : LINKS.entrySet()) {
            Role role = entry.getKey();
            String html = render(role, "dashboard", 4);
            String linksHtml = primaryNav(html);
            List<String> expectedLinks = entry.getValue();
            expectedLinks.forEach(path -> assertThat(html).as("%s link", role).contains("href=\"" + path + "\""));

            for (Role other : Role.values()) {
                if (other == role) continue;
                String prefix = "/" + other.name().toLowerCase(Locale.ROOT) + "/";
                assertThat(html).as("links for %s must not leak into %s menu", other, role).doesNotContain(prefix);
            }

            String activeDashboard = anchorFor(linksHtml, "/" + role.name().toLowerCase(Locale.ROOT) + "/dashboard");
            assertThat(activeDashboard).contains("aria-current=\"page\"");
            for (String path : expectedLinks) {
                if (!path.endsWith("/dashboard")) assertThat(anchorFor(linksHtml, path)).doesNotContain("aria-current");
            }
            assertThat(html).contains("name=\"_csrf\"", "value=\"csrf-test-token\"");
            assertThat(html.contains("notification-count")).isEqualTo(role == Role.PATIENT);
        }
    }

    @Test
    void unreadNotificationBadgeIsShownOnlyForPatientsWithUnreadItems() {
        String patientWithUnread = render(Role.PATIENT, "notifications", 2);
        String patientWithoutUnread = render(Role.PATIENT, "notifications", 0);
        String doctor = render(Role.DOCTOR, "dashboard", 2);

        assertThat(patientWithUnread).contains("class=\"notification-count\"", ">2</span>");
        assertThat(patientWithoutUnread).doesNotContain("notification-count");
        assertThat(doctor).doesNotContain("notification-count", "/patient/notifications");
        assertThat(anchorFor(patientWithUnread, "/patient/notifications")).contains("aria-current=\"page\"");
        assertThat(anchorFor(render(Role.PATIENT, "notifications", 0), "/patient/notifications")).contains("aria-current=\"page\"");
    }

    private String render(Role role, String activePage, int unreadCount) {
        User user = User.builder().id(1).name("Demo User").email("demo@example.test").role(role).build();
        List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>(List.of(
                new SimpleGrantedAuthority("ROLE_" + role.name())));
        if (role == Role.ADMIN) authorities.add(new SimpleGrantedAuthority("PERM_PAYMENT_AUDIT_VIEW"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, authorities));

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext).buildExchange(request, response);
        WebContext context = new WebContext(exchange, Locale.ENGLISH);
        context.setVariable("user", user);
        context.setVariable("activePage", activePage);
        context.setVariable("unreadCount", unreadCount);
        context.setVariable("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "csrf-test-token"));
        return templateEngine.process(new TemplateSpec("layout/base", Set.of("nav"), TemplateMode.HTML, Map.of()), context);
    }

    private static String anchorFor(String html, String path) {
        Matcher matcher = ANCHOR.matcher(html);
        while (matcher.find()) {
            if (path.equals(matcher.group(1))) return matcher.group();
        }
        throw new AssertionError("No anchor for " + path + " in rendered navigation");
    }

    private static String primaryNav(String html) {
        int start = html.indexOf("<ul class=\"primary-nav\"");
        int end = html.indexOf("</ul>", start);
        if (start < 0 || end < 0) throw new AssertionError("Primary navigation is missing from rendered fragment");
        return html.substring(start, end + "</ul>".length());
    }

}
