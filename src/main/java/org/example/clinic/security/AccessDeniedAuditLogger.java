package org.example.clinic.security;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

@Component
public class AccessDeniedAuditLogger {
    private static final Logger log = LoggerFactory.getLogger(AccessDeniedAuditLogger.class);

    public void logUrlDenial(HttpServletRequest request, Authentication authentication) {
        String path = request.getRequestURI();
        String rule = path.startsWith("/admin/") ? "URL_ROLE_ADMIN"
                : path.startsWith("/receptionist/") ? "URL_ROLE_RECEPTIONIST"
                : path.startsWith("/doctor/") ? "URL_ROLE_DOCTOR"
                : path.startsWith("/patient/") ? "URL_ROLE_PATIENT"
                : "URL_AUTHENTICATED";
        logDenial(request, authentication, rule);
    }

    public void logMethodDenial(HttpServletRequest request, Authentication authentication) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        String rule = methodRule(method, path);
        logDenial(request, authentication, rule);
    }

    private String methodRule(String method, String path) {
        if ("POST".equals(method)) {
            if ("/patient/appointments/book".equals(path)) return "PERM_APPOINTMENT_BOOK";
            if (path.matches("/patient/appointments/\\d+/cancel")) {
                return "PERM_APPOINTMENT_CANCEL_OWN + access.canCancelAppointment";
            }
            if (path.matches("/patient/appointments/\\d+/reschedule")) {
                return "PERM_APPOINTMENT_RESCHEDULE_OWN + access.canRescheduleAppointment";
            }
            if (path.matches("/patient/appointments/\\d+/reschedule/offers/\\d+/accept")) {
                return "PERM_APPOINTMENT_RESCHEDULE_OWN + access.canAcceptOffer";
            }
            if (path.matches("/receptionist/appointments/\\d+/cancel")) {
                return "PERM_APPOINTMENT_CANCEL_ANY + access.canCancelAppointment";
            }
            if (path.matches("/patient/payments/\\d+/(checkout|refresh)")) {
                return "PERM_PAYMENT_OWN + access.canPayOrder";
            }
            if (path.matches("/doctor/appointments/\\d+/record")) {
                return "PERM_RECORD_WRITE_ASSIGNED + access.canAccessRecord";
            }
            if ("/patient/api/chat".equals(path)) return "PERM_ASSISTANT_USE";
            if (path.matches("/admin/users(/\\d+/delete|/create)")) return "PERM_USER_MANAGE";
            if ("/admin/doctors/create".equals(path) || path.matches("/admin/doctors/\\d+/(toggle|delete)")) {
                return "PERM_DOCTOR_MANAGE";
            }
            if (path.matches("/admin/doctors/\\d+/schedules(/\\d+/(quota|delete|edit)|/(create|copy))")) {
                return "PERM_SCHEDULE_MANAGE";
            }
            if (path.matches("/admin/doctors/\\d+/time-off(/\\d+/delete|/create)")) {
                return "PERM_TIME_OFF_MANAGE";
            }
            if (path.matches("/admin/medicines(/create|/\\d+/(delete|stock))")) return "PERM_MEDICINE_MANAGE";
            if ("/admin/services/new".equals(path) || path.matches("/admin/services/\\d+/(edit|toggle)")) {
                return "PERM_SERVICE_MANAGE";
            }
            if (path.matches("/admin/services/\\d+/price")) return "PERM_SERVICE_PRICE_EDIT";
            if ("/doctor/profile".equals(path) || "/patient/profile".equals(path)
                    || "/receptionist/profile".equals(path)) return "PERM_PROFILE_EDIT_OWN";
            if (path.matches("/receptionist/queue/\\d+/(call|done)")) return "PERM_QUEUE_MANAGE";
            if (path.matches("/receptionist/prescriptions/\\d+/(invoice|handover|cash)")) {
                return "PERM_PRESCRIPTION_PROCESS";
            }
        }
        if ("GET".equals(method) && path.matches("/doctor/appointments/\\d+/record")) {
            return "PERM_RECORD_WRITE_ASSIGNED + access.canAccessRecord";
        }
        if ("GET".equals(method) && path.matches("/patient/appointments/\\d+/reschedule")) {
            return "PERM_APPOINTMENT_RESCHEDULE_OWN + access.canRescheduleAppointment";
        }
        if ("GET".equals(method) && path.matches("/admin/doctors/\\d+/time-off")) {
            return "PERM_TIME_OFF_MANAGE";
        }
        return "METHOD_SECURITY";
    }

    private void logDenial(HttpServletRequest request, Authentication authentication, String rule) {
        String userId = authentication != null && authentication.getPrincipal() instanceof ClinicPrincipal principal
                ? String.valueOf(principal.getId()) : "anonymous";
        String role = authentication == null ? "ANONYMOUS" : authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .findFirst()
                .orElse("ANONYMOUS");
        log.warn("Access denied userId={} role={} method={} path={} rule={}", userId, role,
                request.getMethod(), request.getRequestURI(), rule);
    }
}
