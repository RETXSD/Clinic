package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.entity.PaymentCallback;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentCallbackAuditServiceTest {
    private final PaymentCallbackAuditWriter writer = mock(PaymentCallbackAuditWriter.class);
    private final ClinicTime clinicTime = mock(ClinicTime.class);
    private final PaymentCallbackAuditService auditService = new PaymentCallbackAuditService(writer, clinicTime);

    @Test
    void writesOnlyTruncatedMetadataAndDoesNotPropagateStorageFailure() {
        when(clinicTime.nowDateTime()).thenReturn(LocalDateTime.of(2026, 12, 19, 12, 30));
        String tooLongId = "A".repeat(70);
        doThrow(new IllegalStateException("db unavailable")).when(writer).write(any());

        assertThatCode(() -> auditService.recordSafely(tooLongId, "S".repeat(35), "2".repeat(12),
                false, "REJECTED_SIGNATURE", "x".repeat(60))).doesNotThrowAnyException();

        verify(writer).write(argThat(callback -> hasExpectedFields(callback)));
    }

    private boolean hasExpectedFields(PaymentCallback callback) {
        return callback.receivedAt().equals(LocalDateTime.of(2026, 12, 19, 12, 30))
                && callback.gatewayOrderId().length() == 64
                && callback.transactionStatus().length() == 30
                && callback.statusCode().length() == 10
                && !callback.signatureValid()
                && callback.outcome().equals("REJECTED_SIGNATURE")
                && callback.remoteAddr().length() == 45;
    }
}
