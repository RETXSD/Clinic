package org.example.clinic.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ControllerAdvice(assignableTypes = {
        AuthController.class,
        AdminController.class,
        PaymentCallbackAuditController.class,
        ClinicOfferingController.class,
        DoctorController.class,
        PatientController.class,
        ReceptionistController.class
})
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final AccessDeniedAuditLogger auditLogger;

    public GlobalExceptionHandler(AccessDeniedAuditLogger auditLogger) {
        this.auditLogger = auditLogger;
    }

    @ExceptionHandler(SecurityException.class)
    public ModelAndView handleSecurityException(SecurityException exception, HttpServletRequest request) {
        auditLogger.logMethodDenial(request, SecurityContextHolder.getContext().getAuthentication());
        return errorPage("error/403", HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ModelAndView handleAccessDeniedException(AccessDeniedException exception, HttpServletRequest request) {
        auditLogger.logMethodDenial(request, SecurityContextHolder.getContext().getAuthentication());
        return errorPage("error/403", HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView handleException(Exception exception) {
        HttpStatusCode status = exception instanceof ErrorResponse errorResponse
                ? errorResponse.getStatusCode()
                : HttpStatus.INTERNAL_SERVER_ERROR;
        if (status.is5xxServerError()) {
            log.error("Unhandled exception while handling a web request", exception);
        }

        String viewName = switch (status.value()) {
            case 404 -> "error/404";
            case 403 -> "error/403";
            default -> status.is4xxClientError() ? "error/400" : "error/500";
        };
        return errorPage(viewName, status);
    }

    private ModelAndView errorPage(String viewName, HttpStatusCode status) {
        ModelAndView modelAndView = new ModelAndView(viewName);
        modelAndView.setStatus(status);
        return modelAndView;
    }
}
