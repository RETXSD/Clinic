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
import java.util.List;

/**
 * DoctorController — handles all doctor-facing pages.
 */
@Controller
@RequestMapping("/doctor")
public class DoctorController {
    private static final Logger log = LoggerFactory.getLogger(DoctorController.class);


    private final UserService userService;
    private final ClinicTime clinicTime;
    private final DoctorService doctorService;
    private final AppointmentService appointmentService;
    private final QueueService queueService;
    private final MedicalRecordService medicalRecordService;
    private final MedicineService medicineService;
    private final NotificationService notificationService;

    public DoctorController(UserService userService,
                            ClinicTime clinicTime,
                            DoctorService doctorService,
                            AppointmentService appointmentService,
                            QueueService queueService,
                            MedicalRecordService medicalRecordService,
                            MedicineService medicineService,
                            NotificationService notificationService) {
        this.userService = userService;
        this.clinicTime = clinicTime;
        this.doctorService = doctorService;
        this.appointmentService = appointmentService;
        this.queueService = queueService;
        this.medicalRecordService = medicalRecordService;
        this.medicineService = medicineService;
        this.notificationService = notificationService;
    }

    private User currentUser(UserDetails ud) {
        return userService.findByEmail(ud.getUsername()).orElseThrow();
    }

    // ── Dashboard ─────────────────────────────────────────────────────────────
    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        Doctor doctor = doctorService.findByUserId(user.getId()).orElse(null);
        LocalDate today = clinicTime.today();

        List<Appointment> todaysAppointments = doctor != null
                ? appointmentService.findByDoctorId(doctor.getId()).stream()
                    .filter(a -> a.getDate().equals(today))
                    .toList()
                : List.of();
        long awaitingConsultationCount = todaysAppointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED)
                .count();
        long completedConsultationCount = todaysAppointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.DONE)
                .count();
        List<Queue> todayQueue = doctor != null
                ? queueService.findByDoctorAndDate(doctor.getId(), today) : List.of();
        Queue nextQueueEntry = todayQueue.stream()
                .filter(entry -> entry.getStatus() == QueueStatus.WAITING)
                .findFirst().orElse(null);
        Appointment nextPatientAppointment = nextQueueEntry == null ? null : todaysAppointments.stream()
                .filter(appointment -> appointment.getId().equals(nextQueueEntry.getAppointmentId()))
                .findFirst().orElse(null);

        model.addAttribute("user", user);
        model.addAttribute("doctor", doctor);
        model.addAttribute("todaysAppointments", todaysAppointments);
        model.addAttribute("todayQueue", todayQueue);
        model.addAttribute("nextPatientAppointment", nextPatientAppointment);
        model.addAttribute("awaitingConsultationCount", awaitingConsultationCount);
        model.addAttribute("completedConsultationCount", completedConsultationCount);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "doctor/dashboard";
    }

    // ── Appointments (today's list) ───────────────────────────────────────────
    @GetMapping("/appointments")
    public String appointments(@AuthenticationPrincipal UserDetails ud,
                               @RequestParam(required = false) String date,
                               Model model) {
        User user = currentUser(ud);
        Doctor doctor = doctorService.findByUserId(user.getId()).orElse(null);
        LocalDate queryDate = date != null ? LocalDate.parse(date) : clinicTime.today();

        List<Appointment> appointments = doctor != null
                ? appointmentService.findByDoctorId(doctor.getId()).stream()
                    .filter(a -> a.getDate().equals(queryDate))
                    .toList()
                : List.of();

        model.addAttribute("user", user);
        model.addAttribute("doctor", doctor);
        model.addAttribute("appointments", appointments);
        model.addAttribute("queryDate", queryDate);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "doctor/appointments";
    }

    // ── Write / view medical record ───────────────────────────────────────────
    @GetMapping("/appointments/{appointmentId}/record")
    @PreAuthorize("hasAuthority('PERM_RECORD_WRITE_ASSIGNED') and @access.canAccessRecord(#appointmentId, authentication)")
    public String recordForm(@AuthenticationPrincipal UserDetails ud,
                             @PathVariable Integer appointmentId, Model model) {
        User user = currentUser(ud);
        Doctor doctor = doctorService.findByUserId(user.getId()).orElseThrow();
        Appointment appointment = appointmentService.findById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var existing = medicalRecordService.findByAppointmentId(appointmentId).orElse(null);
        if (existing != null) {
            existing.setPrescription(medicalRecordService.findPrescriptionByMedicalRecordId(existing.getId()).orElse(null));
            if (existing.getPrescription() != null) existing.getPrescription().setItems(
                    medicalRecordService.findPrescriptionItems(existing.getPrescription().getId()));
        }
        model.addAttribute("user", user);
        model.addAttribute("appointment", appointment);
        model.addAttribute("existingRecord", existing);
        model.addAttribute("medicines", medicineService.findAll());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "doctor/record-form";
    }

    @PostMapping("/appointments/{appointmentId}/record")
    @PreAuthorize("hasAuthority('PERM_RECORD_WRITE_ASSIGNED') and @access.canAccessRecord(#appointmentId, authentication)")
    public String saveRecord(@AuthenticationPrincipal UserDetails ud,
                             @PathVariable Integer appointmentId,
                             @RequestParam String complaint,
                             @RequestParam String diagnosis,
                             @RequestParam(required = false) String notes,
                             @RequestParam(required = false) List<String> medicineIds,
                             @RequestParam(required = false) List<String> quantities,
                             @RequestParam(required = false) List<String> dosageInstructions,
                             RedirectAttributes redirect) {
        User user = currentUser(ud);
        Doctor doctor = doctorService.findByUserId(user.getId()).orElseThrow();
        Appointment appointment = appointmentService.findById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            if (appointment.getStatus() != AppointmentStatus.CONFIRMED) throw new IllegalStateException("The appointment has not been paid or has already been completed.");
            if (medicalRecordService.findByAppointmentId(appointmentId).isPresent()) throw new IllegalStateException("A medical record already exists for this appointment.");

            List<PrescriptionItem> items = new java.util.ArrayList<>();
            int rowCount = Math.max(medicineIds == null ? 0 : medicineIds.size(), Math.max(quantities == null ? 0 : quantities.size(), dosageInstructions == null ? 0 : dosageInstructions.size()));
            for (int i = 0; i < rowCount; i++) {
                String medicineId = medicineIds != null && i < medicineIds.size() ? medicineIds.get(i) : "";
                if (medicineId == null || medicineId.isBlank()) continue;
                String quantity = quantities != null && i < quantities.size() ? quantities.get(i) : "";
                String dosage = dosageInstructions != null && i < dosageInstructions.size() ? dosageInstructions.get(i) : "";
                int qty = Integer.parseInt(quantity);
                if (qty < 1 || dosage == null || dosage.isBlank()) throw new IllegalArgumentException("Each medicine must have a quantity and dosage instructions.");
                Medicine medicine = medicineService.findById(Integer.parseInt(medicineId)).orElseThrow(() -> new IllegalArgumentException("Medicine not found."));
                items.add(PrescriptionItem.builder().medicineId(medicine.getId()).medicineName(medicine.getName())
                        .medicineUnit(medicine.getUnit()).quantity(qty).dosageInstructions(dosage.trim()).build());
            }

            MedicalRecord record = MedicalRecord.builder().appointmentId(appointmentId).doctorId(doctor.getId())
                    .complaint(complaint).diagnosis(diagnosis).notes(notes).build();
            medicalRecordService.saveConsultation(record, items);
            redirect.addFlashAttribute("successMsg", items.isEmpty()
                    ? "Medical record saved. No medicines were prescribed."
                    : "Medical record and prescription saved. The pharmacy will check stock and create an invoice.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
            return "redirect:/doctor/appointments/" + appointmentId + "/record";
        }
        return "redirect:/doctor/appointments";
    }

    // ── My records history ────────────────────────────────────────────────────
    @GetMapping("/records")
    public String records(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        Doctor doctor = doctorService.findByUserId(user.getId()).orElse(null);
        model.addAttribute("user", user);
        model.addAttribute("records", doctor != null
                ? medicalRecordService.findByDoctorId(doctor.getId()) : List.of());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "doctor/records";
    }

    // ── Profile (view & update) ───────────────────────────────────────────────
    @GetMapping("/profile")
    public String profilePage(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "doctor/profile";
    }

    @PostMapping("/profile")
    @PreAuthorize("hasAuthority('PERM_PROFILE_EDIT_OWN')")
    public String updateProfile(@Valid @ModelAttribute UserProfileForm form,
                                BindingResult bindingResult,
                                @AuthenticationPrincipal UserDetails ud,
                                RedirectAttributes redirect) {
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.firstMessage(bindingResult));
            return "redirect:/doctor/profile";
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
        return "redirect:/doctor/profile";
    }
}
