package org.example.clinic.controller;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class FlashMessagesTest {

    private static final String FALLBACK = "Try again.";

    private final Logger log = mock(Logger.class);

    @Test
    void blankUserMessagesUseTheFallback() {
        assertThat(FlashMessages.userMessage(new IllegalArgumentException(), log, FALLBACK))
                .isEqualTo(FALLBACK);
        assertThat(FlashMessages.userMessage(new IllegalStateException("  "), log, FALLBACK))
                .isEqualTo(FALLBACK);
    }

    @Test
    void unexpectedExceptionsAreLoggedWithStackTraceAndUseFallback() {
        RuntimeException exception = new RuntimeException("private details");

        assertThat(FlashMessages.userMessage(exception, log, FALLBACK)).isEqualTo(FALLBACK);

        verify(log).error("Unexpected error while handling controller request", exception);
    }

    @Test
    void securityAndResponseStatusExceptionsAreRethrown() {
        SecurityException securityException = new SecurityException("forbidden");
        ResponseStatusException responseStatusException = new ResponseStatusException(HttpStatus.NOT_FOUND);

        assertThatThrownBy(() -> FlashMessages.userMessage(securityException, log, FALLBACK))
                .isSameAs(securityException);
        assertThatThrownBy(() -> FlashMessages.userMessage(responseStatusException, log, FALLBACK))
                .isSameAs(responseStatusException);
    }
}
