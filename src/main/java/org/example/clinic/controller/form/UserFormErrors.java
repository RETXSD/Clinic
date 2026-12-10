package org.example.clinic.controller.form;

import org.springframework.validation.BindingResult;
import org.springframework.validation.ObjectError;

public final class UserFormErrors {

    public static final String REGISTRATION_EMAIL_UNAVAILABLE = "This email cannot be used for registration.";

    private UserFormErrors() {}

    public static String firstMessage(BindingResult bindingResult) {
        return bindingResult.getAllErrors().stream()
                .map(ObjectError::getDefaultMessage)
                .filter(message -> message != null && !message.isBlank())
                .findFirst()
                .orElse("Please check the submitted account details.");
    }
}
