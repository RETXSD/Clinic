package org.example.clinic.dao;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RescheduleOfferDaoImplTest {
    @Mock private JdbcTemplate jdbc;

    @Test
    void expiresAllElapsedOfferedRowsWithOneParameterizedUpdate() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 16, 18, 30);
        RescheduleOfferDaoImpl dao = new RescheduleOfferDaoImpl(jdbc);

        dao.expireOffers(now);

        verify(jdbc).update("UPDATE reschedule_offers SET status='EXPIRED' WHERE status='OFFERED' AND expires_at<=?",
                java.sql.Timestamp.valueOf(now));
    }
}
