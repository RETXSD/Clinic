package org.example.clinic.controller;

import org.slf4j.Logger;
import org.springframework.web.server.ResponseStatusException;

public final class FlashMessages {
    public static final String GENERIC_FALLBACK = "Something went wrong. Please try again.";

    private FlashMessages() {}

    public static String userMessage(Exception exception, Logger log, String fallback) {
        if (exception instanceof SecurityException securityException) throw securityException;
        if (exception instanceof ResponseStatusException responseStatusException) throw responseStatusException;
        if (exception instanceof NumberFormatException) return "Please enter a valid number.";
        if (exception instanceof IllegalArgumentException || exception instanceof IllegalStateException) {
            String message = exception.getMessage();
            return message == null || message.isBlank() ? fallback : message;
        }

        log.error("Unexpected error while handling controller request", exception);
        return fallback;
    }
}
