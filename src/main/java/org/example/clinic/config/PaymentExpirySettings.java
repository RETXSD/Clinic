package org.example.clinic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PaymentExpirySettings {
    private final int minutes;

    public PaymentExpirySettings(@Value("${clinic.payments.expiry-minutes:60}") int minutes) {
        if (minutes < 1) {
            throw new IllegalArgumentException("clinic.payments.expiry-minutes must be at least 1.");
        }
        this.minutes = minutes;
    }

    public int minutes() {
        return minutes;
    }
}
