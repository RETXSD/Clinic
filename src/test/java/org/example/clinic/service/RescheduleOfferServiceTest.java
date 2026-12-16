package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.RescheduleOfferSettings;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.RescheduleOfferDao;
import org.example.clinic.dao.ScheduleDateKey;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.Specialization;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RescheduleOfferServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
    private static final LocalDateTime NOW = TODAY.atTime(9, 0);
    private static final int PATIENT_ID = 10;

    @Mock private RescheduleOfferDao offerDao;
    @Mock private PaymentOrderDao paymentOrderDao;
    @Mock private AppointmentService appointmentService;
    @Mock private AppointmentChangeService appointmentChangeService;
    @Mock private BookableSlotService bookableSlotService;
    @Mock private ClinicTime clinicTime;

    private RescheduleOfferService service;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(clinicTime.today()).thenReturn(TODAY);
        org.mockito.Mockito.lenient().when(clinicTime.nowDateTime()).thenReturn(NOW);
        org.mockito.Mockito.lenient().when(bookableSlotService.horizonDays()).thenReturn(14);
        org.mockito.Mockito.lenient().when(appointmentService.findActiveScheduleDatesByPatient(PATIENT_ID, TODAY, TODAY.plusDays(13)))
                .thenReturn(Set.of(new ScheduleDateKey(9, TODAY.plusDays(1))));
        service = new RescheduleOfferService(offerDao, paymentOrderDao, appointmentService,
                appointmentChangeService, bookableSlotService, clinicTime, new RescheduleOfferSettings(48));
    }

    @Test
    void selectsTwoNearestSlotsAndPrefersSameDoctorForEqualDateAndTime() {
        Appointment appointment = appointment();
        when(bookableSlotService.findBookable(Specialization.GENERAL)).thenReturn(List.of(
                slot(1, 30, TODAY.plusDays(1), "09:00", "10:00", false),
                slot(2, 22, TODAY.plusDays(1), "09:00", "10:00", false),
                slot(3, 22, TODAY.plusDays(2), "08:00", "09:00", false),
                slot(4, 22, TODAY.plusDays(1), "08:00", "09:00", true),
                slot(9, 22, TODAY.plusDays(1), "09:00", "10:00", false)));
        List<RescheduleOfferView> offered = service.replaceOffers(appointment);

        ArgumentCaptor<org.example.clinic.entity.RescheduleOffer> captor =
                ArgumentCaptor.forClass(org.example.clinic.entity.RescheduleOffer.class);
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(offerDao);
        order.verify(offerDao).supersedeOfferedByAppointment(50);
        verify(offerDao, org.mockito.Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(org.example.clinic.entity.RescheduleOffer::getScheduleId)
                .containsExactly(2, 1);
        assertThat(offered).extracting(RescheduleOfferView::scheduleId).containsExactly(2, 1);
        assertThat(captor.getAllValues()).allSatisfy(offer -> {
            assertThat(offer.getCreatedAt()).isEqualTo(NOW);
            assertThat(offer.getExpiresAt()).isEqualTo(NOW.plusHours(48));
        });
    }

    @Test
    void offersFewerThanTwoAndReturnsNoOfferWhenNoSlotsAreFree() {
        when(bookableSlotService.findBookable(Specialization.GENERAL)).thenReturn(List.of(
                slot(1, 22, TODAY.plusDays(2), "08:00", "09:00", false)));
        service.replaceOffers(appointment());
        verify(offerDao).save(any());

        org.mockito.Mockito.reset(offerDao);
        when(bookableSlotService.findBookable(Specialization.GENERAL)).thenReturn(List.of(
                slot(2, 22, TODAY.plusDays(1), "08:00", "09:00", true)));
        assertThat(service.replaceOffers(appointment())).isEmpty();
        verify(offerDao, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void notificationTextListsOptionsOrExplainsThereIsNoSlot() {
        RescheduleOfferView first = new RescheduleOfferView(1, 50, 2, TODAY.plusDays(1),
                LocalTime.of(8, 0), LocalTime.NOON, 22, "Dr A", NOW.plusHours(48));
        assertThat(RescheduleOfferService.notificationOptions(List.of(first)))
                .isEqualTo("Option 1: Thu 2026-12-17 08:00-12:00 with Dr A");
        assertThat(RescheduleOfferService.notificationOptions(List.of())).isEqualTo("No slot is available right now.");
    }

    private Appointment appointment() {
        return Appointment.builder().id(50).patientId(PATIENT_ID).doctorId(22).scheduleId(9)
                .date(TODAY.plusDays(1)).time(LocalTime.of(13, 0)).specialization(Specialization.GENERAL).build();
    }

    private BookableSlot slot(int schedule, int doctor, LocalDate date, String start, String end, boolean full) {
        return new BookableSlot(schedule, doctor, "Dr " + doctor, date,
                LocalTime.parse(start), LocalTime.parse(end), 4, full ? 0 : 2, full);
    }
}
