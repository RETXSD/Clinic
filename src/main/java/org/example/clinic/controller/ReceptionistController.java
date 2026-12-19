package org.example.clinic.controller;

import jakarta.validation.Valid;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.entity.*;
import org.example.clinic.service.*;
import org.example.clinic.controller.form.UserFormErrors;
import org.example.clinic.controller.form.UserProfileForm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.List;

/**
 * ReceptionistController — queue, prescription dispensing, appointments.
 */
@Controller
@RequestMapping("/receptionist")
public class ReceptionistController {
    private static final Logger log = LoggerFactory.getLogger(ReceptionistController.class);


    private final UserService userService;
    private final ClinicTime clinicTime;
    private final AppointmentService appointmentService;
    private final AppointmentChangeService appointmentChangeService;
    private final QueueService queueService;
    private final MedicalRecordService medicalRecordService;
    private final TransactionService transactionService;
    private final DoctorService doctorService;
    private final NotificationService notificationService;
    private final PaymentOrderService paymentOrderService;
    private final RescheduleOfferService rescheduleOfferService;

    public ReceptionistController(UserService userService,
                                  ClinicTime clinicTime,
                                  AppointmentService appointmentService,
                                  AppointmentChangeService appointmentChangeService,
                                  QueueService queueService,
                                  MedicalRecordService medicalRecordService,
                                  TransactionService transactionService,
                                  DoctorService doctorService,
                                  NotificationService notificationService,
                                  PaymentOrderService paymentOrderService,
                                  RescheduleOfferService rescheduleOfferService) {
        this.userService = userService;
        this.clinicTime = clinicTime;
        this.appointmentService = appointmentService;
        this.appointmentChangeService = appointmentChangeService;
        this.queueService = queueService;
        this.medicalRecordService = medicalRecordService;
        this.transactionService = transactionService;
        this.doctorService = doctorService;
        this.notificationService = notificationService;
        this.paymentOrderService = paymentOrderService;
        this.rescheduleOfferService = rescheduleOfferService;
    }

    private User currentUser(UserDetails ud) {
        return userService.findByEmail(ud.getUsername()).orElseThrow();
    }

    private List<Appointment> latestBookings() {
        return appointmentService.findAll().stream()
                .sorted(Comparator.comparing(Appointment::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(15)
                .toList();
    }

    // ── Dashboard ─────────────────────────────────────────────────────────────
    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        LocalDate today = clinicTime.today();
        List<Appointment> pending    = appointmentService.findByStatus(AppointmentStatus.PENDING);
        List<Appointment> confirmedToday = appointmentService.findByStatus(AppointmentStatus.CONFIRMED).stream()
                .filter(a -> a.getDate().equals(today)).toList();
        List<Appointment> completedToday = appointmentService.findByStatus(AppointmentStatus.DONE).stream()
                .filter(a -> a.getDate().equals(today)).toList();
        List<Appointment> needsRescheduling = appointmentService.findByStatus(AppointmentStatus.PENDING_RESCHEDULE);
        long refundsToProcess = paymentOrderService.findAllOrders().stream()
                .filter(order -> order.getRefundStatus() == RefundStatus.REQUESTED)
                .count();
        List<Appointment> todayConsultations = java.util.stream.Stream
                .concat(confirmedToday.stream(), completedToday.stream())
                .sorted(java.util.Comparator.comparing(Appointment::getTime))
                .toList();

        model.addAttribute("user", user);
        model.addAttribute("pendingCount", pending.size());
        model.addAttribute("awaitingPaymentCount", appointmentService.findByStatus(AppointmentStatus.APPROVED_AWAITING_PAYMENT).size());
        model.addAttribute("awaitingConsultationCount", confirmedToday.size());
        model.addAttribute("completedConsultationCount", completedToday.size());
        model.addAttribute("todayConsultations", todayConsultations);
        model.addAttribute("pendingAppointments", pending);
        model.addAttribute("needsReschedulingCount", needsRescheduling.size());
        model.addAttribute("refundsToProcessCount", refundsToProcess);
        model.addAttribute("latestBookings", latestBookings());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "receptionist/dashboard";
    }

    // ── Appointments management ───────────────────────────────────────────────
    @GetMapping("/appointments")
    public String appointments(@RequestParam(required = false) String date,
                               @AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        LocalDate queryDate = date != null ? LocalDate.parse(date) : clinicTime.today();
        List<Doctor> doctors = doctorService.findAllActive();
        List<Appointment> appointments = appointmentService.findAll();
        List<Appointment> needsRescheduling = appointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.PENDING_RESCHEDULE)
                .sorted(Comparator.comparing(Appointment::getRescheduleRequestedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        Map<Integer, Integer> openRescheduleOfferCounts = rescheduleOfferService
                .groupOpenByAppointmentIds(needsRescheduling.stream().map(Appointment::getId).toList())
                .entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().size()));
        needsRescheduling.forEach(a -> openRescheduleOfferCounts.putIfAbsent(a.getId(), 0));
        List<Appointment> appointmentsOnDate = appointments.stream()
                .filter(appointment -> queryDate.equals(appointment.getDate()))
                .sorted(Comparator.comparing(Appointment::getTime,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        var hasRescheduleOffers = rescheduleOfferService.hasOpenOffers(
                appointmentsOnDate.stream().map(Appointment::getId).toList());

        List<DoctorAppointmentSummary> doctorSummaries = doctors.stream()
                .map(doctor -> new DoctorAppointmentSummary(
                        doctor,
                        appointments.stream()
                                .filter(a -> queryDate.equals(a.getDate()))
                                .filter(a -> doctor.getId().equals(a.getDoctorId()))
                                .filter(a -> a.getStatus() != AppointmentStatus.CANCELLED)
                                .toList()))
                .toList();

        List<Appointment> unassignedRequests = appointments.stream()
                .filter(a -> queryDate.equals(a.getDate()))
                .filter(a -> a.getDoctorId() == null)
                .filter(a -> a.getStatus() != AppointmentStatus.CANCELLED)
                .toList();

        model.addAttribute("user", user);
        model.addAttribute("queryDate", queryDate);
        model.addAttribute("appointmentsOnDate", appointmentsOnDate);
        model.addAttribute("needsRescheduling", needsRescheduling);
        model.addAttribute("openRescheduleOfferCounts", openRescheduleOfferCounts);
        model.addAttribute("hasRescheduleOffers", hasRescheduleOffers);
        model.addAttribute("doctorSummaries", doctorSummaries);
        model.addAttribute("unassignedRequests", unassignedRequests);
        model.addAttribute("latestBookings", latestBookings());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "receptionist/appointments";
    }

    @GetMapping("/appointments/doctor/{doctorId}")
    @PreAuthorize("hasAuthority('PERM_APPOINTMENT_CANCEL_ANY')")
    public String doctorAppointments(@PathVariable Integer doctorId,
                                     @RequestParam(required = false) String date,
                                     @AuthenticationPrincipal UserDetails ud,
                                     Model model) {
        User user = currentUser(ud);
        LocalDate queryDate = date != null ? LocalDate.parse(date) : clinicTime.today();
        Doctor doctor = doctorService.findById(doctorId)
                .filter(Doctor::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<Appointment> appointments = appointmentService.findByDateAndDoctorId(queryDate, doctorId);
        var hasRescheduleOffers = rescheduleOfferService.hasOpenOffers(
                appointments.stream().map(Appointment::getId).toList());

        model.addAttribute("user", user);
        model.addAttribute("doctor", doctor);
        model.addAttribute("queryDate", queryDate);
        model.addAttribute("appointments", appointments);
        model.addAttribute("hasRescheduleOffers", hasRescheduleOffers);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "receptionist/appointment-detail";
    }

    public record DoctorAppointmentSummary(Doctor doctor, List<Appointment> appointments) {}

    @PostMapping("/appointments/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_APPOINTMENT_CANCEL_ANY') and @access.canCancelAppointment(#id, authentication)")
    public String cancel(@PathVariable Integer id,
                         @RequestParam(required = false) String reason,
                         @AuthenticationPrincipal UserDetails ud,
                         RedirectAttributes redirect) {
        User user = currentUser(ud);
        try {
            appointmentChangeService.cancel(id, new Actor(Actor.Role.RECEPTIONIST, user.getId()), reason);
            redirect.addFlashAttribute("successMsg", "Appointment cancelled.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/receptionist/appointments";
    }

    // ── Queue management ──────────────────────────────────────────────────────
    @GetMapping("/queue")
    public String queue(@AuthenticationPrincipal UserDetails ud,
                        @RequestParam(required = false) Integer doctorId,
                        @RequestParam(required = false) String date,
                        Model model) {
        User user = currentUser(ud);
        LocalDate queryDate;
        try {
            queryDate = date == null || date.isBlank() ? clinicTime.today() : LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        // Inactive doctors can still have queue entries on earlier dates.
        List<Doctor> doctors = doctorService.findAll();
        if (doctorId != null && doctors.stream().noneMatch(doctor -> doctorId.equals(doctor.getId()))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        List<Queue> queueList = doctorId != null
                ? queueService.findByDoctorAndDate(doctorId, queryDate)
                : queueService.findByDate(queryDate);

        model.addAttribute("user", user);
        model.addAttribute("doctors", doctors);
        model.addAttribute("selectedDoctorId", doctorId);
        model.addAttribute("queryDate", queryDate);
        model.addAttribute("queueList", queueList);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "receptionist/queue";
    }

    @PostMapping("/queue/{id}/call")
    @PreAuthorize("hasAuthority('PERM_QUEUE_MANAGE')")
    public String callNext(@PathVariable Integer id, @RequestParam(required = false) Integer doctorId,
                           @RequestParam(required = false) String date, RedirectAttributes redirect) {
        queueService.callNext(id);
        redirect.addFlashAttribute("successMsg", "Patient called.");
        return redirectToQueue(redirect, doctorId, date);
    }

    @PostMapping("/queue/{id}/done")
    @PreAuthorize("hasAuthority('PERM_QUEUE_MANAGE')")
    public String markDone(@PathVariable Integer id, @RequestParam(required = false) Integer doctorId,
                           @RequestParam(required = false) String date, RedirectAttributes redirect) {
        queueService.markDone(id);
        redirect.addFlashAttribute("successMsg", "Marked as done.");
        return redirectToQueue(redirect, doctorId, date);
    }

    private String redirectToQueue(RedirectAttributes redirect, Integer doctorId, String date) {
        if (doctorId != null) redirect.addAttribute("doctorId", doctorId);
        if (date != null && !date.isBlank()) redirect.addAttribute("date", date);
        return "redirect:/receptionist/queue";
    }

    // ── Prescriptions ─────────────────────────────────────────────────────────
    @GetMapping("/prescriptions")
    public String prescriptions(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        List<Prescription> prescriptions = new java.util.ArrayList<>();
        for (PrescriptionStatus status : List.of(PrescriptionStatus.PENDING, PrescriptionStatus.READY_FOR_PAYMENT, PrescriptionStatus.READY_FOR_PICKUP)) {
            prescriptions.addAll(medicalRecordService.findPrescriptionsByStatus(status));
        }
        for (Prescription prescription : prescriptions) {
            MedicalRecord record = medicalRecordService.findById(prescription.getMedicalRecordId()).orElse(null);
            if (record != null) {
                Appointment appointment = appointmentService.findById(record.getAppointmentId()).orElse(null);
                if (appointment != null) {
                    prescription.setPatientName(appointment.getPatientName());
                    prescription.setAppointmentDate(appointment.getDate());
                }
                record.setPrescription(prescription);
                prescription.setMedicalRecord(record);
            }
            prescription.setItems(medicalRecordService.findPrescriptionItems(prescription.getId()));
            prescription.setPaymentOrder(paymentOrderService.findPrescriptionOrder(prescription.getId()).orElse(null));
        }
        model.addAttribute("user", user);
        model.addAttribute("prescriptions", prescriptions);
        model.addAttribute("orders", paymentOrderService.findAllOrders());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "receptionist/prescriptions";
    }

    @PostMapping("/prescriptions/{prescriptionId}/invoice")
    @PreAuthorize("hasAuthority('PERM_PRESCRIPTION_PROCESS')")
    public String invoice(@PathVariable Integer prescriptionId,
                          @AuthenticationPrincipal UserDetails ud,
                          RedirectAttributes redirect) {
        try {
            paymentOrderService.createPrescriptionOrder(prescriptionId, currentUser(ud).getId());
            redirect.addFlashAttribute("successMsg", "Prescription invoice created and stock reserved until payment or invoice expiry.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/receptionist/prescriptions";
    }

    @PostMapping("/prescriptions/{prescriptionId}/handover")
    @PreAuthorize("hasAuthority('PERM_PRESCRIPTION_PROCESS')")
    public String handover(@PathVariable Integer prescriptionId,
                           @AuthenticationPrincipal UserDetails ud,
                           RedirectAttributes redirect) {
        try {
            paymentOrderService.markPrescriptionHandedOver(prescriptionId, currentUser(ud).getId());
            redirect.addFlashAttribute("successMsg", "Medicine handed over and prescription marked as completed.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/receptionist/prescriptions";
    }

    @PostMapping("/prescriptions/{prescriptionId}/cash")
    @PreAuthorize("hasAuthority('PERM_PRESCRIPTION_PROCESS')")
    public String completeWithCash(@PathVariable Integer prescriptionId,
                                   @AuthenticationPrincipal UserDetails ud,
                                   RedirectAttributes redirect) {
        try {
            paymentOrderService.completePrescriptionWithCash(prescriptionId, currentUser(ud).getId());
            redirect.addFlashAttribute("successMsg", "Cash payment recorded and prescription marked as handed over.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg", FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/receptionist/prescriptions";
    }

    // ── Transactions history ──────────────────────────────────────────────────
    @GetMapping("/transactions")
    public String transactions(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        List<PaymentOrder> orders = paymentOrderService.findAllOrders();
        model.addAttribute("user", user);
        model.addAttribute("paymentOrders", orders);
        model.addAttribute("refundOrders", orders.stream()
                .filter(order -> order.getRefundStatus() == RefundStatus.REQUESTED).toList());
        model.addAttribute("transactions", transactionService.findAll());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "receptionist/transactions";
    }

    @PostMapping("/transactions/{orderId}/refund-done")
    @PreAuthorize("hasAuthority('PERM_REFUND_PROCESS') and @access.canProcessRefund(#orderId, authentication)")
    public String refundDone(@PathVariable Integer orderId,
                             @AuthenticationPrincipal UserDetails ud,
                             RedirectAttributes redirect) {
        User user = currentUser(ud);
        try {
            appointmentChangeService.markRefunded(orderId, user.getId());
            redirect.addFlashAttribute("successMsg", "Refund marked as completed.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/receptionist/transactions";
    }

    // ── Profile ───────────────────────────────────────────────────────────────
    @GetMapping("/profile")
    public String profilePage(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "receptionist/profile";
    }

    @PostMapping("/profile")
    @PreAuthorize("hasAuthority('PERM_PROFILE_EDIT_OWN')")
    public String updateProfile(@Valid @ModelAttribute UserProfileForm form,
                                BindingResult bindingResult,
                                @AuthenticationPrincipal UserDetails ud,
                                RedirectAttributes redirect) {
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.firstMessage(bindingResult));
            return "redirect:/receptionist/profile";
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
        return "redirect:/receptionist/profile";
    }
}
