package org.example.clinic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RescheduleOfferSettings {
    private final int offerValidHours;

    public RescheduleOfferSettings(@Value("${clinic.reschedule.offer-valid-hours:48}") int offerValidHours) {
        if (offerValidHours < 1) {
            throw new IllegalArgumentException("clinic.reschedule.offer-valid-hours must be at least 1.");
        }
        this.offerValidHours = offerValidHours;
    }

    public int offerValidHours() {
        return offerValidHours;
    }
}
