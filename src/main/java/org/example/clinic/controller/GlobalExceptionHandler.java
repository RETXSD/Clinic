package org.example.clinic.controller;

import org.springframework.http.HttpStatus;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ControllerAdvice(assignableTypes = {
        AuthController.class,
        AdminController.class,
        AppointmentSlotController.class,
        ClinicOfferingController.class,
        DoctorController.class,
        PatientController.class,
        ReceptionistController.class
})
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(SecurityException.class)
    public ModelAndView handleSecurityException(SecurityException exception) {
        return errorPage("error/403", HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView handleException(Exception exception) {
        log.error("Unhandled exception while handling a web request", exception);
        return errorPage("error/500", HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private ModelAndView errorPage(String viewName, HttpStatus status) {
        ModelAndView modelAndView = new ModelAndView(viewName);
        modelAndView.setStatus(status);
        return modelAndView;
    }
}
