package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.RescheduleOfferSettings;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.RescheduleOfferDao;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.CommerceOrderType;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.RescheduleOffer;
import org.example.clinic.entity.RescheduleOfferStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RescheduleOfferAcceptanceTest {
    private static final int APPOINTMENT_ID = 42;
    private static final int OFFER_ID = 17;
    private static final int ORDER_ID = 99;
    private static final int PATIENT_ID = 8;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
    private static final LocalDateTime NOW = TODAY.atTime(9, 0);

    @Mock private RescheduleOfferDao offerDao;
    @Mock private PaymentOrderDao paymentOrderDao;
    @Mock private AppointmentService appointmentService;
    @Mock private AppointmentChangeService appointmentChangeService;
    @Mock private BookableSlotService bookableSlotService;
    @Mock private ClinicTime clinicTime;

    private RescheduleOfferService service;

    @BeforeEach
    void setUp() {
        service = new RescheduleOfferService(offerDao, paymentOrderDao, appointmentService,
                appointmentChangeService, bookableSlotService, clinicTime, new RescheduleOfferSettings(48));
        lenient().when(clinicTime.nowDateTime()).thenReturn(NOW);
        lenient().when(offerDao.findById(OFFER_ID)).thenReturn(Optional.of(offer(NOW.plusHours(1))));
        lenient().when(paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), APPOINTMENT_ID))
                .thenReturn(Optional.of(PaymentOrder.builder().id(ORDER_ID).build()));
        lenient().when(paymentOrderDao.lockById(ORDER_ID)).thenReturn(Optional.of(PaymentOrder.builder().id(ORDER_ID).build()));
        lenient().when(appointmentService.lockById(APPOINTMENT_ID)).thenReturn(Optional.of(Appointment.builder()
                .id(APPOINTMENT_ID).patientId(PATIENT_ID).status(AppointmentStatus.PENDING_RESCHEDULE).build()));
        lenient().when(offerDao.lockById(OFFER_ID)).thenReturn(Optional.of(offer(NOW.plusHours(1))));
        lenient().when(offerDao.markAccepted(OFFER_ID, APPOINTMENT_ID, NOW)).thenReturn(true);
    }

    @Test
    void acceptanceLocksOrderThenAppointmentThenOfferAndSupersedesOtherOffers() {
        assertThat(service.accept(APPOINTMENT_ID, OFFER_ID, new Actor(Actor.Role.PATIENT, PATIENT_ID)))
                .isEqualTo(OfferAcceptanceResult.ACCEPTED);

        InOrder locks = inOrder(paymentOrderDao, appointmentService, offerDao);
        locks.verify(paymentOrderDao).lockById(ORDER_ID);
        locks.verify(appointmentService).lockById(APPOINTMENT_ID);
        locks.verify(offerDao).lockById(OFFER_ID);
        verify(appointmentChangeService).move(APPOINTMENT_ID, 12, TODAY.plusDays(1),
                new Actor(Actor.Role.PATIENT, PATIENT_ID), AppointmentChangeService.Kind.FORCED);
        verify(offerDao).markAccepted(OFFER_ID, APPOINTMENT_ID, NOW);
        verify(offerDao).supersedeOfferedByAppointment(APPOINTMENT_ID);
    }

    @Test
    void expiredOfferIsMarkedAndNotMoved() {
        when(offerDao.findById(OFFER_ID)).thenReturn(Optional.of(offer(NOW.minusSeconds(1))));
        when(offerDao.lockById(OFFER_ID)).thenReturn(Optional.of(offer(NOW.minusSeconds(1))));

        assertThat(service.accept(APPOINTMENT_ID, OFFER_ID, new Actor(Actor.Role.PATIENT, PATIENT_ID)))
                .isEqualTo(OfferAcceptanceResult.EXPIRED);

        verify(offerDao).markExpired(OFFER_ID, APPOINTMENT_ID, NOW);
        verify(appointmentChangeService, never()).move(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void offerForAnotherAppointmentIsRejectedBeforeLockingRows() {
        when(offerDao.findById(OFFER_ID)).thenReturn(Optional.of(RescheduleOffer.builder()
                .id(OFFER_ID).appointmentId(500).build()));

        assertThat(service.accept(APPOINTMENT_ID, OFFER_ID, new Actor(Actor.Role.PATIENT, PATIENT_ID)))
                .isEqualTo(OfferAcceptanceResult.DIFFERENT_APPOINTMENT);
        verify(paymentOrderDao, never()).lockById(org.mockito.ArgumentMatchers.any());
        verify(appointmentService, never()).lockById(org.mockito.ArgumentMatchers.any());
    }

    private RescheduleOffer offer(LocalDateTime expiresAt) {
        return RescheduleOffer.builder().id(OFFER_ID).appointmentId(APPOINTMENT_ID)
                .scheduleId(12).offerDate(TODAY.plusDays(1)).status(RescheduleOfferStatus.OFFERED)
                .createdAt(NOW.minusHours(1)).expiresAt(expiresAt).build();
    }
}
