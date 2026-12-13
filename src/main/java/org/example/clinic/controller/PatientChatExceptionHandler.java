package org.example.clinic.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.example.clinic.security.AccessDeniedAuditLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = PatientChatController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PatientChatExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(PatientChatExceptionHandler.class);
    private final AccessDeniedAuditLogger auditLogger;

    public PatientChatExceptionHandler(AccessDeniedAuditLogger auditLogger) {
        this.auditLogger = auditLogger;
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<PatientChatController.ChatResponse> handleSecurityException(
            SecurityException exception, HttpServletRequest request) {
        auditLogger.logMethodDenial(request, SecurityContextHolder.getContext().getAuthentication());
        return error(HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<PatientChatController.ChatResponse> handleAccessDeniedException(
            AccessDeniedException exception, HttpServletRequest request) {
        auditLogger.logMethodDenial(request, SecurityContextHolder.getContext().getAuthentication());
        return error(HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<PatientChatController.ChatResponse> handleConstraintViolation(ConstraintViolationException exception) {
        return error(HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<PatientChatController.ChatResponse> handleException(Exception exception) {
        HttpStatusCode status = exception instanceof ErrorResponse errorResponse
                ? errorResponse.getStatusCode()
                : HttpStatus.INTERNAL_SERVER_ERROR;
        if (status.is5xxServerError()) {
            log.error("Unhandled exception while handling a patient chat request", exception);
        }
        return error(status);
    }

    private ResponseEntity<PatientChatController.ChatResponse> error(HttpStatusCode status) {
        return ResponseEntity.status(status)
                .body(new PatientChatController.ChatResponse(
                        "The assistant is temporarily unavailable. Please try again shortly.", "INFO", null));
    }
}
