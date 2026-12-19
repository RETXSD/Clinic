package org.example.clinic.controller;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.example.clinic.config.ClinicTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.example.clinic.entity.*;
import org.example.clinic.service.*;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.controller.form.UserFormErrors;
import org.example.clinic.controller.form.UserProfileForm;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PatientController — handles all patient-facing pages.
 */
@Controller
@RequestMapping("/patient")
public class PatientController {

    private static final Logger log = LoggerFactory.getLogger(PatientController.class);

    private final UserService userService;
    private final ClinicTime clinicTime;
    private final AppointmentService appointmentService;
    private final AppointmentChangeService appointmentChangeService;
    private final DoctorService doctorService;
    private final MedicalRecordService medicalRecordService;
    private final NotificationService notificationService;
    private final TransactionService transactionService;
    private final DeepSeekChatService deepSeekChatService;
    private final ClinicOfferingService clinicOfferingService;
    private final PaymentOrderService paymentOrderService;
    private final AppointmentBookingService appointmentBookingService;
    private final BookableSlotService bookableSlotService;
    private final RescheduleOfferService rescheduleOfferService;
    private final ForcedRescheduleService forcedRescheduleService;

    public PatientController(UserService userService,
                             ClinicTime clinicTime,
                             AppointmentService appointmentService,
                             AppointmentChangeService appointmentChangeService,
                             DoctorService doctorService,
                             MedicalRecordService medicalRecordService,
                             NotificationService notificationService,
                             TransactionService transactionService,
                             DeepSeekChatService deepSeekChatService,
                             ClinicOfferingService clinicOfferingService,
                             PaymentOrderService paymentOrderService,
                             AppointmentBookingService appointmentBookingService,
                             BookableSlotService bookableSlotService,
                             RescheduleOfferService rescheduleOfferService,
                             ForcedRescheduleService forcedRescheduleService) {
        this.userService = userService;
        this.clinicTime = clinicTime;
        this.appointmentService = appointmentService;
        this.appointmentChangeService = appointmentChangeService;
        this.doctorService = doctorService;
        this.medicalRecordService = medicalRecordService;
        this.notificationService = notificationService;
        this.transactionService = transactionService;
        this.deepSeekChatService = deepSeekChatService;
        this.clinicOfferingService = clinicOfferingService;
        this.paymentOrderService = paymentOrderService;
        this.appointmentBookingService = appointmentBookingService;
        this.bookableSlotService = bookableSlotService;
        this.rescheduleOfferService = rescheduleOfferService;
        this.forcedRescheduleService = forcedRescheduleService;
    }

    // ── Helper: resolve current user ──────────────────────────────────────────
    private User currentUser(UserDetails ud) {
        return userService.findByEmail(ud.getUsername()).orElseThrow();
    }

    @GetMapping("/assistant")
    public String assistant(@AuthenticationPrincipal UserDetails ud, Model model, HttpSession session) {
        User user = currentUser(ud);
        // Isolate a tab's transcript across accounts and logins without exposing the session cookie.
        if (session.getAttribute("chatScope") == null) {
            session.setAttribute("chatScope", UUID.randomUUID().toString());
        }
        model.addAttribute("chatScope", user.getId() + ":" + session.getAttribute("chatScope"));
        model.addAttribute("user", user);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        model.addAttribute("chatbotConfigured", deepSeekChatService.isConfigured());
        return "patient/assistant";
    }

    // ── Dashboard ─────────────────────────────────────────────────────────────
    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        List<Appointment> appointments = appointmentService.findByPatientId(user.getId());
        int unread = notificationService.countUnread(user.getId());
        LocalDate today = clinicTime.today();

        model.addAttribute("user", user);
        model.addAttribute("appointments", appointments);
        model.addAttribute("unreadCount", unread);
        model.addAttribute("upcomingCount", appointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED && a.getDate().isAfter(today.minusDays(1)))
                .count());
        return "patient/dashboard";
    }

    // ── Appointments list ─────────────────────────────────────────────────────
    @GetMapping("/appointments")
    public String appointments(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        List<Appointment> appointments = appointmentService.findByPatientId(user.getId());
        Map<Integer, List<RescheduleOfferView>> offersByAppointment = rescheduleOfferService.groupOpenByAppointmentIds(
                appointments.stream().map(Appointment::getId).toList());
        int cutoffHours = appointmentChangeService.cancellationCutoffHours();
        var now = clinicTime.nowDateTime();
        List<PatientAppointmentView> appointmentViews = appointments.stream().map(appointment -> {
            appointment.setPaymentOrder(paymentOrderService.findAppointmentOrder(appointment.getId()).orElse(null));
            boolean cancellationClosed = appointment.getStatus() == AppointmentStatus.CONFIRMED
                    && appointment.getDate().atTime(appointment.getTime()).isBefore(now.plusHours(cutoffHours));
            boolean canCancel = switch (appointment.getStatus()) {
                case PENDING, APPROVED_AWAITING_PAYMENT, PENDING_RESCHEDULE -> true;
                case CONFIRMED -> !cancellationClosed;
                default -> false;
            };
            boolean refundExpected = appointment.getPaymentOrder() != null
                    && appointment.getPaymentOrder().getStatus() == CommerceOrderStatus.PAID;
            int maxRescheduleChanges = appointmentChangeService.maxPatientRescheduleChanges();
            int remainingRescheduleChanges = Math.max(0, maxRescheduleChanges - appointment.getRescheduleCount());
            boolean rescheduleCutoffClosed = appointment.getStatus() == AppointmentStatus.CONFIRMED
                    && appointment.getDate().atTime(appointment.getTime())
                    .isBefore(now.plusHours(appointmentChangeService.rescheduleCutoffHours()));
            boolean canReschedule = appointment.getStatus() == AppointmentStatus.CONFIRMED
                    && remainingRescheduleChanges > 0 && !rescheduleCutoffClosed;
            String rescheduleReason = appointment.getStatus() == AppointmentStatus.CONFIRMED && !canReschedule
                    ? remainingRescheduleChanges == 0 ? "No changes left"
                    : "Reschedule closed: starts within " + appointmentChangeService.rescheduleCutoffHours() + " hours"
                    : null;
            String forcedReason = switch (appointment.getRescheduleReason() == null
                    ? "" : appointment.getRescheduleReason().name()) {
                case "DOCTOR_ABSENT" -> "Your doctor is unavailable on that day.";
                case "NOT_EXAMINED" -> "You could not be seen.";
                default -> null;
            };
            return new PatientAppointmentView(appointment, canCancel, cancellationClosed,
                    refundExpected, cutoffHours, canReschedule, rescheduleReason, remainingRescheduleChanges,
                    forcedReason, offersByAppointment.getOrDefault(appointment.getId(), List.of()));
        }).toList();
        model.addAttribute("user", user);
        model.addAttribute("appointments", appointmentViews);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "patient/appointments";
    }

    // ── Book appointment ──────────────────────────────────────────────────────
    @GetMapping("/appointments/book")
    public String bookForm(@AuthenticationPrincipal UserDetails ud,
                           @RequestParam(required = false) Integer offeringId,
                           Model model) {
        User user = currentUser(ud);
        List<ClinicOffering> offerings = clinicOfferingService.findAllActive();
        ClinicOffering selectedOffering = offeringId == null ? null : clinicOfferingService.findById(offeringId)
                .filter(ClinicOffering::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<BookableSlot> slots = selectedOffering == null
                ? List.of() : bookableSlotService.findBookable(selectedOffering.getSpecialization());
        model.addAttribute("user", user);
        model.addAttribute("offerings", offerings);
        model.addAttribute("selectedOffering", selectedOffering);
        model.addAttribute("slots", slots);
        model.addAttribute("horizonDays", bookableSlotService.horizonDays());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "patient/book-appointment";
    }

    @PostMapping("/appointments/book")
    @PreAuthorize("hasAuthority('PERM_APPOINTMENT_BOOK')")
    public String bookAppointment(@AuthenticationPrincipal UserDetails ud,
                                  @RequestParam Integer offeringId,
                                  @RequestParam(required = false) String slot,
                                  @RequestParam(required = false) String notes,
                                  RedirectAttributes redirect) {
        User user = currentUser(ud);
        PaymentOrder paymentOrder;
        try {
            if (!paymentOrderService.isConfigured()) {
                throw new IllegalStateException("Online payment is not configured. Please contact the clinic.");
            }
            ClinicOffering offering = clinicOfferingService.findById(offeringId)
                    .filter(ClinicOffering::isActive)
                    .orElseThrow(() -> new IllegalArgumentException("This service is no longer available."));
            if (offering.getPrice() == null || offering.getPrice().signum() <= 0) {
                throw new IllegalArgumentException("The service price has not been configured. Please contact the receptionist.");
            }
            SlotSelection selection = parseSlot(slot);
            Appointment appt = Appointment.builder()
                    .patientId(user.getId())
                    .serviceId(offering.getId())
                    .serviceNameSnapshot(offering.getName())
                    .servicePriceSnapshot(offering.getPrice())
                    .type(offering.getType())
                    .specialization(offering.getSpecialization())
                    .notes(notes)
                    .build();
            paymentOrder = appointmentBookingService.book(appt, selection.scheduleId(), selection.date());
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("errorMsg", e.getMessage());
            redirect.addAttribute("offeringId", offeringId);
            return "redirect:/patient/appointments/book";
        } catch (Exception e) {
            log.error("Failed to book appointment", e);
            redirect.addFlashAttribute("errorMsg", "Booking failed. Please try again.");
            redirect.addAttribute("offeringId", offeringId);
            return "redirect:/patient/appointments/book";
        }

        try {
            return "redirect:" + paymentOrderService.checkoutUrl(paymentOrder.getId(), user.getId());
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Appointment was booked but checkout could not be started", e);
            redirect.addFlashAttribute("errorMsg", "Your appointment is saved, but payment could not be started. Retry it from Transactions.");
            return "redirect:/patient/transactions";
        }
    }

    private SlotSelection parseSlot(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Please choose a time slot.");
        }
        String[] parts = value.split("\\|", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("Please choose a time slot.");
        }
        try {
            int scheduleId = Integer.parseInt(parts[0].strip());
            LocalDate date = LocalDate.parse(parts[1].strip());
            if (scheduleId < 1) throw new IllegalArgumentException("Please choose a time slot.");
            return new SlotSelection(scheduleId, date);
        } catch (NumberFormatException | DateTimeParseException exception) {
            throw new IllegalArgumentException("Please choose a time slot.");
        }
    }

    private record SlotSelection(Integer scheduleId, LocalDate date) {}

    // ── Cancel appointment ────────────────────────────────────────────────────
    @PostMapping("/appointments/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_APPOINTMENT_CANCEL_OWN') and @access.canCancelAppointment(#id, authentication)")
    public String cancelAppointment(@AuthenticationPrincipal UserDetails ud,
                                    @PathVariable Integer id,
                                    @RequestParam(required = false) String reason,
                                    RedirectAttributes redirect) {
        User user = currentUser(ud);
        try {
            appointmentChangeService.cancel(id, new Actor(Actor.Role.PATIENT, user.getId()), reason);
            redirect.addFlashAttribute("successMsg", "Appointment cancelled.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/patient/appointments";
    }

    public record PatientAppointmentView(Appointment appointment, boolean canCancel,
                                         boolean cancellationClosed, boolean refundExpected,
                                         int cutoffHours, boolean canReschedule,
                                         String rescheduleReason, int remainingRescheduleChanges,
                                         String forcedReason, List<RescheduleOfferView> offers) {}

    @GetMapping("/appointments/{id}/reschedule")
    @PreAuthorize("hasAuthority('PERM_APPOINTMENT_RESCHEDULE_OWN') and @access.canRescheduleAppointment(#id, authentication)")
    public String rescheduleForm(@PathVariable Integer id,
                                 @AuthenticationPrincipal UserDetails ud,
                                 Model model,
                                 RedirectAttributes redirect) {
        User user = currentUser(ud);
        Appointment appointment = appointmentService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED
                && appointment.getStatus() != AppointmentStatus.PENDING_RESCHEDULE) {
            redirect.addFlashAttribute("errorMsg", "Only confirmed appointments can be rescheduled.");
            return "redirect:/patient/appointments";
        }
        List<BookableSlot> slots = bookableSlotService.findBookable(appointment.getSpecialization()).stream()
                .filter(slot -> !slot.scheduleId().equals(appointment.getScheduleId())
                        || !slot.date().equals(appointment.getDate()))
                .toList();
        model.addAttribute("user", user);
        model.addAttribute("appointment", appointment);
        model.addAttribute("slots", slots);
        model.addAttribute("remainingChanges", Math.max(0, appointmentChangeService.maxPatientRescheduleChanges()
                - appointment.getRescheduleCount()));
        model.addAttribute("horizonDays", bookableSlotService.horizonDays());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "patient/reschedule-appointment";
    }

    @PostMapping("/appointments/{id}/reschedule")
    @PreAuthorize("hasAuthority('PERM_APPOINTMENT_RESCHEDULE_OWN') and @access.canRescheduleAppointment(#id, authentication)")
    public String rescheduleAppointment(@PathVariable Integer id,
                                        @RequestParam(required = false) String slot,
                                        @AuthenticationPrincipal UserDetails ud,
                                        RedirectAttributes redirect) {
        User user = currentUser(ud);
        Appointment appointment = appointmentService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            SlotSelection selection = parseSlot(slot);
            AppointmentChangeService.Kind kind = appointment.getStatus() == AppointmentStatus.PENDING_RESCHEDULE
                    ? AppointmentChangeService.Kind.FORCED : AppointmentChangeService.Kind.VOLUNTARY;
            appointmentChangeService.move(id, selection.scheduleId(), selection.date(),
                    new Actor(Actor.Role.PATIENT, user.getId()), kind);
            redirect.addFlashAttribute("successMsg", "Appointment rescheduled.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/patient/appointments";
    }

    @PostMapping("/appointments/{id}/reschedule/offers/{offerId}/accept")
    @PreAuthorize("hasAuthority('PERM_APPOINTMENT_RESCHEDULE_OWN') and @access.canAcceptOffer(#offerId, authentication)")
    public String acceptRescheduleOffer(@PathVariable Integer id, @PathVariable Integer offerId,
                                        @AuthenticationPrincipal UserDetails ud,
                                        RedirectAttributes redirect) {
        User user = currentUser(ud);
        appointmentService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            OfferAcceptanceResult result = rescheduleOfferService.accept(id, offerId,
                    new Actor(Actor.Role.PATIENT, user.getId()));
            switch (result) {
                case ACCEPTED -> redirect.addFlashAttribute("successMsg", "Appointment rescheduled.");
                case EXPIRED -> {
                    redirect.addFlashAttribute("errorMsg", "This offer has expired. Choose another time.");
                    return "redirect:/patient/appointments/" + id + "/reschedule";
                }
                case UNAVAILABLE -> {
                    redirect.addFlashAttribute("errorMsg", "This offer is no longer available. Choose another time.");
                    return "redirect:/patient/appointments/" + id + "/reschedule";
                }
                case DIFFERENT_APPOINTMENT -> {
                    redirect.addFlashAttribute("errorMsg", "This offer does not belong to this appointment.");
                    return "redirect:/patient/appointments/" + id + "/reschedule";
                }
            }
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (IllegalStateException exception) {
            if (isStaleOffer(exception)) {
                try {
                    forcedRescheduleService.refreshOffers(id, offerId);
                } catch (Exception refreshException) {
                    log.error("Could not refresh forced-reschedule offers for appointment {}", id, refreshException);
                }
                redirect.addFlashAttribute("errorMsg", "That time is no longer available. Here are new options.");
                return "redirect:/patient/appointments/" + id + "/reschedule";
            }
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(exception, log, FlashMessages.GENERIC_FALLBACK));
            return "redirect:/patient/appointments/" + id + "/reschedule";
        } catch (Exception exception) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(exception, log, FlashMessages.GENERIC_FALLBACK));
            return "redirect:/patient/appointments/" + id + "/reschedule";
        }
        return "redirect:/patient/appointments";
    }

    private boolean isStaleOffer(IllegalStateException exception) {
        return "This time slot is full. Please choose another one.".equals(exception.getMessage())
                || "The doctor is not available on this date.".equals(exception.getMessage())
                || "You already have a booking in this time slot.".equals(exception.getMessage());
    }

    // ── Medical records ───────────────────────────────────────────────────────
    @GetMapping("/records")
    public String medicalRecords(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("records", medicalRecordService.findByPatientId(user.getId()));
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "patient/records";
    }

    // ── Notifications ─────────────────────────────────────────────────────────
    @GetMapping("/notifications")
    public String notifications(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        notificationService.markAllAsRead(user.getId());
        model.addAttribute("user", user);
        model.addAttribute("notifications", notificationService.findByUserId(user.getId()));
        model.addAttribute("unreadCount", 0);
        return "patient/notifications";
    }

    // ── Transactions ──────────────────────────────────────────────────────────
    @GetMapping("/transactions")
    public String transactions(@AuthenticationPrincipal UserDetails ud,
                               @RequestParam(required = false) Integer payment,
                               Model model, RedirectAttributes redirect) {
        User user = currentUser(ud);
        if (payment != null) {
            try {
                paymentOrderService.refreshStatus(payment, user.getId());
                redirect.addFlashAttribute("successMsg", "Payment status checked with Midtrans.");
            } catch (SecurityException | ResponseStatusException e) {
                throw e;
            } catch (Exception e) {
                redirect.addFlashAttribute("errorMsg", "Midtrans has not confirmed this payment yet. Use Refresh to check again shortly.");
            }
            return "redirect:/patient/transactions";
        }
        model.addAttribute("user", user);
        model.addAttribute("paymentOrders", paymentOrderService.findPatientOrders(user.getId()));
        model.addAttribute("transactions", transactionService.findByPatientId(user.getId()));
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "patient/transactions";
    }

    @GetMapping("/prescriptions")
    public String prescriptions(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        var records = medicalRecordService.findByPatientId(user.getId());
        var prescriptions = records.stream()
                .map(record -> medicalRecordService.findPrescriptionByMedicalRecordId(record.getId())
                        .map(prescription -> {
                            prescription.setItems(medicalRecordService.findPrescriptionItems(prescription.getId()));
                            prescription.setMedicalRecord(record);
                            prescription.setPaymentOrder(paymentOrderService.findPrescriptionOrder(prescription.getId()).orElse(null));
                            return prescription;
                        }).orElse(null))
                .filter(java.util.Objects::nonNull).toList();
        model.addAttribute("user", user);
        model.addAttribute("prescriptions", prescriptions);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "patient/prescriptions";
    }

    @PostMapping("/payments/{orderId}/checkout")
    @PreAuthorize("hasAuthority('PERM_PAYMENT_OWN') and @access.canPayOrder(#orderId, authentication)")
    public String checkout(@AuthenticationPrincipal UserDetails ud, @PathVariable Integer orderId, RedirectAttributes redirect) {
        try {
            return "redirect:" + paymentOrderService.checkoutUrl(orderId, currentUser(ud).getId());
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
            return "redirect:/patient/transactions";
        }
    }

    @PostMapping("/payments/{orderId}/refresh")
    @PreAuthorize("hasAuthority('PERM_PAYMENT_OWN') and @access.canPayOrder(#orderId, authentication)")
    public String refreshPayment(@AuthenticationPrincipal UserDetails ud, @PathVariable Integer orderId, RedirectAttributes redirect) {
        try {
            paymentOrderService.refreshStatus(orderId, currentUser(ud).getId());
            redirect.addFlashAttribute("successMsg", "Payment status updated.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/patient/transactions";
    }

    // ── Profile ───────────────────────────────────────────────────────────────
    @GetMapping("/profile")
    public String profilePage(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "patient/profile";
    }

    @PostMapping("/profile")
    @PreAuthorize("hasAuthority('PERM_PROFILE_EDIT_OWN')")
    public String updateProfile(@Valid @ModelAttribute UserProfileForm form,
                                BindingResult bindingResult,
                                @AuthenticationPrincipal UserDetails ud,
                                RedirectAttributes redirect) {
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.firstMessage(bindingResult));
            return "redirect:/patient/profile";
        }

        User user = currentUser(ud);
        try {
            userService.updateProfile(user.getId(), form.name(), form.email(), form.passwordOrNull());
            redirect.addFlashAttribute("successMsg", "Profile updated successfully.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (IllegalArgumentException | DataIntegrityViolationException e) {
            redirect.addFlashAttribute("errorMsg", "This email cannot be used for this account.");
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/patient/profile";
    }
}
