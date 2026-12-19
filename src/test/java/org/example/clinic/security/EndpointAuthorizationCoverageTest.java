package org.example.clinic.security;

import org.example.clinic.controller.AdminController;
import org.example.clinic.controller.AuthController;
import org.example.clinic.controller.ClinicOfferingController;
import org.example.clinic.controller.DoctorController;
import org.example.clinic.controller.PatientChatController;
import org.example.clinic.controller.PatientController;
import org.example.clinic.controller.PaymentCallbackAuditController;
import org.example.clinic.controller.PaymentController;
import org.example.clinic.controller.ReceptionistController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.method.HandlerMethod;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "clinic.payments.cleanup-initial-delay-ms=2147483647")
class EndpointAuthorizationCoverageTest {
    // Public routes are intentionally unauthenticated: root/login/register pages, registration,
    // the friendly 403 page, and the Midtrans callback verified by its signed payload.
    private static final Set<String> PUBLIC_HANDLER_ALLOWLIST = Set.of(
            "AuthController#root", "AuthController#loginPage", "AuthController#registerPage",
            "AuthController#register", "AuthController#accessDenied", "PaymentController#notification");

    // These are read-only pages guarded by the matching role URL rules in SecurityConfig.
    // Resource-changing and id-sensitive pages must have an explicit @PreAuthorize permission/policy.
    private static final Set<String> ROLE_ONLY_GET_HANDLER_ALLOWLIST = Set.of(
            "AdminController#dashboard", "AdminController#users", "AdminController#doctors",
            "AdminController#medicines", "ClinicOfferingController#page",
            "DoctorController#dashboard", "DoctorController#appointments", "DoctorController#records",
            "DoctorController#profilePage", "PatientController#assistant", "PatientController#dashboard",
            "PatientController#appointments", "PatientController#bookForm", "PatientController#medicalRecords",
            "PatientController#notifications", "PatientController#transactions", "PatientController#prescriptions",
            "PatientController#profilePage", "ReceptionistController#dashboard", "ReceptionistController#appointments",
            "ReceptionistController#queue", "ReceptionistController#prescriptions",
            "ReceptionistController#transactions", "ReceptionistController#profilePage");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void everyApplicationRequestHandlerHasMethodPermissionOrAnExplicitPublicOrRoleOnlyEntry() {
        List<String> unprotected = unprotectedHandlers(applicationHandlers(handlerMapping));
        Set<String> allowlisted = java.util.stream.Stream.concat(PUBLIC_HANDLER_ALLOWLIST.stream(),
                ROLE_ONLY_GET_HANDLER_ALLOWLIST.stream()).collect(Collectors.toSet());

        assertThat(unprotected).as("unannotated handlers must be explicitly reviewed").containsOnlyElementsOf(allowlisted);
    }

    @Test
    void coverageDetectorRejectsANewUnannotatedHandler() throws Exception {
        HandlerMethod probe = new HandlerMethod(new UnannotatedProbeController(),
                UnannotatedProbeController.class.getDeclaredMethod("newEndpoint"));

        assertThat(unprotectedHandlers(List.of(probe))).containsExactly("UnannotatedProbeController#newEndpoint");
    }

    static List<HandlerMethod> applicationHandlers(RequestMappingHandlerMapping mapping) {
        return mapping.getHandlerMethods().values().stream()
                .filter(handler -> handler.getBeanType().getPackageName().startsWith("org.example.clinic.controller"))
                .toList();
    }

    static List<String> unprotectedHandlers(List<HandlerMethod> handlers) {
        return handlers.stream()
                .filter(handler -> handler.getMethodAnnotation(PreAuthorize.class) == null
                        && handler.getBeanType().getAnnotation(PreAuthorize.class) == null)
                .map(handler -> handler.getBeanType().getSimpleName() + "#" + handler.getMethod().getName())
                .distinct().sorted().toList();
    }

    @Controller
    static class UnannotatedProbeController {
        @GetMapping("/coverage-probe")
        String newEndpoint() { return "test"; }
    }
}
