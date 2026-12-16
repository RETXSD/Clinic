package org.example.clinic.service;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.RescheduleOfferSettings;
import org.example.clinic.dao.PaymentOrderDao;
import org.example.clinic.dao.RescheduleOfferDao;
import org.example.clinic.dao.ScheduleDateKey;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.CommerceOrderType;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.RescheduleOffer;
import org.example.clinic.entity.RescheduleOfferStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RescheduleOfferService {
    private static final DateTimeFormatter OPTION_DATE_FORMAT = DateTimeFormatter.ofPattern("EEE yyyy-MM-dd", java.util.Locale.ENGLISH);

    private final RescheduleOfferDao offerDao;
    private final PaymentOrderDao paymentOrderDao;
    private final AppointmentService appointmentService;
    private final AppointmentChangeService appointmentChangeService;
    private final BookableSlotService bookableSlotService;
    private final ClinicTime clinicTime;
    private final RescheduleOfferSettings settings;

    public RescheduleOfferService(RescheduleOfferDao offerDao, PaymentOrderDao paymentOrderDao,
                                  AppointmentService appointmentService,
                                  AppointmentChangeService appointmentChangeService,
                                  BookableSlotService bookableSlotService, ClinicTime clinicTime,
                                  RescheduleOfferSettings settings) {
        this.offerDao = offerDao;
        this.paymentOrderDao = paymentOrderDao;
        this.appointmentService = appointmentService;
        this.appointmentChangeService = appointmentChangeService;
        this.bookableSlotService = bookableSlotService;
        this.clinicTime = clinicTime;
        this.settings = settings;
    }

    public boolean belongsToPatient(Integer offerId, Integer patientId) {
        return offerDao.findPatientId(offerId).map(patientId::equals).orElse(true);
    }

    public List<RescheduleOfferView> findOpenByAppointmentIds(Collection<Integer> appointmentIds) {
        return offerDao.findOpenByAppointmentIds(appointmentIds, clinicTime.nowDateTime());
    }

    public Map<Integer, List<RescheduleOfferView>> groupOpenByAppointmentIds(Collection<Integer> appointmentIds) {
        Map<Integer, List<RescheduleOfferView>> grouped = new HashMap<>();
        for (RescheduleOfferView offer : findOpenByAppointmentIds(appointmentIds)) {
            grouped.computeIfAbsent(offer.appointmentId(), ignored -> new ArrayList<>()).add(offer);
        }
        return grouped;
    }

    public Map<Integer, Boolean> hasOpenOffers(Collection<Integer> appointmentIds) {
        Map<Integer, Boolean> result = new HashMap<>();
        if (appointmentIds == null) return result;
        appointmentIds.forEach(id -> result.put(id, false));
        for (RescheduleOfferView offer : findOpenByAppointmentIds(appointmentIds)) {
            result.put(offer.appointmentId(), true);
        }
        return result;
    }

    public void expireUnavailable(Integer offerId, Integer appointmentId) {
        offerDao.markUnavailable(offerId, appointmentId);
    }

    public int expireOffers(LocalDateTime now) {
        return offerDao.expireOffers(now);
    }

    /** Called inside ForcedRescheduleService's appointment transaction. Existing offers are superseded first. */
    public List<RescheduleOfferView> replaceOffers(Appointment appointment) {
        offerDao.supersedeOfferedByAppointment(appointment.getId());
        LocalDate today = clinicTime.today();
        LocalDate lastDate = today.plusDays(bookableSlotService.horizonDays() - 1L);
        Set<ScheduleDateKey> patientAppointments = appointmentService.findActiveScheduleDatesByPatient(
                appointment.getPatientId(), today, lastDate);

        List<BookableSlot> selected = bookableSlotService.findBookable(appointment.getSpecialization()).stream()
                .filter(slot -> !slot.full())
                .filter(slot -> !slot.scheduleId().equals(appointment.getScheduleId())
                        || !slot.date().equals(appointment.getDate()))
                .filter(slot -> !patientAppointments.contains(new ScheduleDateKey(slot.scheduleId(), slot.date())))
                .sorted(Comparator.comparing(BookableSlot::date)
                        .thenComparing(BookableSlot::startTime)
                        .thenComparing(slot -> !slot.doctorId().equals(appointment.getDoctorId()))
                        .thenComparing(BookableSlot::doctorName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .limit(2)
                .toList();

        LocalDateTime now = clinicTime.nowDateTime();
        LocalDateTime expiresAt = now.plusHours(settings.offerValidHours());
        List<RescheduleOfferView> offers = new ArrayList<>(selected.size());
        for (BookableSlot slot : selected) {
            RescheduleOffer offer = RescheduleOffer.builder()
                    .appointmentId(appointment.getId())
                    .scheduleId(slot.scheduleId())
                    .offerDate(slot.date())
                    .status(RescheduleOfferStatus.OFFERED)
                    .createdAt(now)
                    .expiresAt(expiresAt)
                    .build();
            offerDao.save(offer);
            offers.add(new RescheduleOfferView(offer.getId(), appointment.getId(), slot.scheduleId(),
                    slot.date(), slot.startTime(), slot.endTime(), slot.doctorId(), slot.doctorName(), expiresAt));
        }
        return List.copyOf(offers);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OfferAcceptanceResult accept(Integer appointmentId, Integer offerId, Actor actor) {
        RescheduleOffer reference = offerDao.findById(offerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!appointmentId.equals(reference.getAppointmentId())) return OfferAcceptanceResult.DIFFERENT_APPOINTMENT;

        var orderReference = paymentOrderDao.findByReference(CommerceOrderType.APPOINTMENT.name(), appointmentId);
        orderReference.ifPresent(found -> paymentOrderDao.lockById(found.getId()));
        Appointment appointment = appointmentService.lockById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        RescheduleOffer offer = offerDao.lockById(offerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!appointmentId.equals(offer.getAppointmentId())) return OfferAcceptanceResult.DIFFERENT_APPOINTMENT;
        if (offer.getStatus() != RescheduleOfferStatus.OFFERED) return OfferAcceptanceResult.UNAVAILABLE;

        LocalDateTime now = clinicTime.nowDateTime();
        if (!offer.getExpiresAt().isAfter(now)) {
            offerDao.markExpired(offerId, appointmentId, now);
            return OfferAcceptanceResult.EXPIRED;
        }
        if (appointment.getStatus() != AppointmentStatus.PENDING_RESCHEDULE) {
            return OfferAcceptanceResult.UNAVAILABLE;
        }
        if (!offerDao.markAccepted(offerId, appointmentId, now)) return OfferAcceptanceResult.EXPIRED;

        appointmentChangeService.move(appointmentId, offer.getScheduleId(), offer.getOfferDate(), actor,
                AppointmentChangeService.Kind.FORCED);
        offerDao.supersedeOfferedByAppointment(appointmentId);
        return OfferAcceptanceResult.ACCEPTED;
    }

    public static String notificationOptions(List<RescheduleOfferView> offers) {
        if (offers == null || offers.isEmpty()) return "No slot is available right now.";
        List<String> lines = new ArrayList<>();
        for (int index = 0; index < offers.size(); index++) {
            RescheduleOfferView offer = offers.get(index);
            lines.add("Option " + (index + 1) + ": " + OPTION_DATE_FORMAT.format(offer.date()) + " "
                    + offer.startTime() + "-" + offer.endTime() + " with " + offer.doctorName());
        }
        return String.join("\n", lines);
    }
}
