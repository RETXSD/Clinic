package org.example.clinic.controller;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.example.clinic.controller.form.UserCreationForm;
import org.example.clinic.controller.form.UserFormErrors;
import org.example.clinic.entity.*;
import org.example.clinic.service.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalTime;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AdminController — full system administration.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final Logger log = LoggerFactory.getLogger(AdminController.class);

    private final UserService userService;
    private final DoctorService doctorService;
    private final DoctorAccountService doctorAccountService;
    private final MedicineService medicineService;
    private final AppointmentService appointmentService;
    private final NotificationService notificationService;
    private final DoctorTimeOffService doctorTimeOffService;
    private final ForcedRescheduleService forcedRescheduleService;

    public AdminController(UserService userService,
                           DoctorService doctorService,
                           DoctorAccountService doctorAccountService,
                           MedicineService medicineService,
                           AppointmentService appointmentService,
                           NotificationService notificationService,
                           DoctorTimeOffService doctorTimeOffService,
                           ForcedRescheduleService forcedRescheduleService) {
        this.userService = userService;
        this.doctorService = doctorService;
        this.doctorAccountService = doctorAccountService;
        this.medicineService = medicineService;
        this.appointmentService = appointmentService;
        this.notificationService = notificationService;
        this.doctorTimeOffService = doctorTimeOffService;
        this.forcedRescheduleService = forcedRescheduleService;
    }

    private User currentUser(UserDetails ud) {
        return userService.findByEmail(ud.getUsername()).orElseThrow();
    }

    // ── Dashboard ─────────────────────────────────────────────────────────────
    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        List<User> allUsers = userService.findAll();

        model.addAttribute("user", user);
        model.addAttribute("totalUsers",    allUsers.size());
        model.addAttribute("totalDoctors",  doctorService.findAll().size());
        model.addAttribute("totalMedicines", medicineService.findAll().size());
        model.addAttribute("totalAppointments", appointmentService.findAll().size());
        model.addAttribute("lowStockMedicines", medicineService.findLowStock(10));
        model.addAttribute("pendingAppointments", appointmentService.findByStatus(AppointmentStatus.PENDING));
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/dashboard";
    }

    // ── User management ───────────────────────────────────────────────────────
    @GetMapping("/users")
    public String users(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("users", userService.findAll());
        model.addAttribute("roles", Role.values());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/users";
    }

    @PostMapping("/users/create")
    @PreAuthorize("hasAuthority('PERM_USER_MANAGE')")
    public String createUser(@Valid @ModelAttribute UserCreationForm form,
                             BindingResult bindingResult,
                             @RequestParam String role,
                             RedirectAttributes redirect) {
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.firstMessage(bindingResult));
            return "redirect:/admin/users";
        }

        Role selectedRole;
        try {
            selectedRole = Role.valueOf(role.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errorMsg", "Choose a valid user role.");
            return "redirect:/admin/users";
        }

        try {
            userService.register(form.name(), form.email(), form.password(), selectedRole.name());
            redirect.addFlashAttribute("successMsg", "User created successfully.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (IllegalArgumentException | DataIntegrityViolationException e) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.REGISTRATION_EMAIL_UNAVAILABLE);
        } catch (Exception e) {
            log.error("Failed to create user", e);
            redirect.addFlashAttribute("errorMsg", "Something went wrong. Please try again.");
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/delete")
    @PreAuthorize("hasAuthority('PERM_USER_MANAGE')")
    public String deleteUser(@PathVariable Integer id, RedirectAttributes redirect) {
        userService.deleteById(id);
        redirect.addFlashAttribute("successMsg", "User deleted.");
        return "redirect:/admin/users";
    }

    // ── Doctor management ─────────────────────────────────────────────────────
    @GetMapping("/doctors")
    public String doctors(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        List<Doctor> doctors = doctorService.findAll();
        Map<Integer, Integer> scheduleCounts = new HashMap<>();
        for (Doctor doctor : doctors) {
            scheduleCounts.put(doctor.getId(), doctorService.findSchedulesByDoctorId(doctor.getId()).size());
        }

        model.addAttribute("user", user);
        model.addAttribute("doctors", doctors);
        model.addAttribute("scheduleCounts", scheduleCounts);
        model.addAttribute("specializations", Specialization.values());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/doctors";
    }

    @GetMapping("/doctors/{id}/schedules")
    @PreAuthorize("hasAuthority('PERM_SCHEDULE_MANAGE')")
    public String doctorSchedules(@PathVariable Integer id,
                                  @AuthenticationPrincipal UserDetails ud,
                                  Model model) {
        Doctor doctor = doctorService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<DoctorSchedule> schedules = doctorService.findSchedulesByDoctorId(id).stream()
                .sorted(Comparator.comparing(DoctorSchedule::getDayOfWeek)
                        .thenComparing(DoctorSchedule::getStartTime))
                .toList();
        User user = currentUser(ud);

        model.addAttribute("user", user);
        model.addAttribute("doctor", doctor);
        model.addAttribute("schedules", schedules);
        model.addAttribute("daysOfWeek", DayOfWeek.values());
        model.addAttribute("scheduledDays", schedules.stream().map(DoctorSchedule::getDayOfWeek).distinct().toList());
        model.addAttribute("defaultQuota", DoctorSchedule.DEFAULT_QUOTA);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/doctor-schedules";
    }

    @GetMapping("/doctors/{id}/time-off")
    @PreAuthorize("hasAuthority('PERM_TIME_OFF_MANAGE')")
    public String doctorTimeOff(@PathVariable Integer id,
                                @AuthenticationPrincipal UserDetails ud,
                                Model model) {
        Doctor doctor = doctorService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("doctor", doctor);
        model.addAttribute("timeOffPeriods", doctorTimeOffService.findByDoctorId(id));
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/doctor-time-off";
    }

    @PostMapping("/doctors/{id}/time-off/create")
    @PreAuthorize("hasAuthority('PERM_TIME_OFF_MANAGE')")
    public String createDoctorTimeOff(@PathVariable Integer id,
                                      @RequestParam(required = false) String date_from,
                                      @RequestParam(required = false) String date_to,
                                      @RequestParam(required = false) String reason,
                                      RedirectAttributes redirect) {
        List<Integer> affectedAppointmentIds;
        try {
            doctorService.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            affectedAppointmentIds = doctorTimeOffService.create(id, parseDate(date_from, "Start date"),
                    parseDate(date_to, "End date"), reason);
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirect.addFlashAttribute("errorMsg", exception.getMessage());
            return "redirect:/admin/doctors/" + id + "/time-off";
        } catch (Exception exception) {
            log.error("Failed to create doctor time off for doctor {}", id, exception);
            redirect.addFlashAttribute("errorMsg", "Could not save time off. Please try again.");
            return "redirect:/admin/doctors/" + id + "/time-off";
        }

        int notified = 0;
        for (Integer appointmentId : affectedAppointmentIds) {
            try {
                forcedRescheduleService.start(appointmentId, RescheduleReason.DOCTOR_ABSENT);
                notified++;
            } catch (Exception exception) {
                log.error("Could not start forced rescheduling for one doctor time off appointment.", exception);
            }
        }
        redirect.addFlashAttribute("successMsg", notified
                + " appointments need rescheduling; the patients were notified");
        return "redirect:/admin/doctors/" + id + "/time-off";
    }

    @PostMapping("/doctors/{id}/time-off/{timeOffId}/delete")
    @PreAuthorize("hasAuthority('PERM_TIME_OFF_MANAGE')")
    public String deleteDoctorTimeOff(@PathVariable Integer id, @PathVariable Integer timeOffId,
                                      RedirectAttributes redirect) {
        try {
            doctorTimeOffService.delete(id, timeOffId);
            redirect.addFlashAttribute("successMsg", "Doctor time off deleted.");
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(exception, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/doctors/" + id + "/time-off";
    }

    private LocalDate parseDate(String value, String label) {
        try {
            if (value == null || value.isBlank()) throw new DateTimeParseException("Required", "", 0);
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(label + " must use YYYY-MM-DD format.");
        }
    }

    @PostMapping("/doctors/{id}/schedules/create")
    @PreAuthorize("hasAuthority('PERM_SCHEDULE_MANAGE')")
    public String createDoctorSchedule(@PathVariable Integer id,
                                       @RequestParam(required = false) String dayOfWeek,
                                       @RequestParam(required = false) String startTime,
                                       @RequestParam(required = false) String endTime,
                                       @RequestParam(required = false) String quota,
                                       RedirectAttributes redirect) {
        try {
            DoctorSchedule schedule = DoctorSchedule.builder()
                    .doctorId(id)
                    .dayOfWeek(parseDayOfWeek(dayOfWeek))
                    .startTime(parseTime(startTime, "Start time"))
                    .endTime(parseTime(endTime, "End time"))
                    .quota(parseQuota(quota))
                    .build();
            doctorService.saveSchedule(schedule);
            redirect.addFlashAttribute("successMsg", "Doctor schedule added.");
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (IllegalArgumentException exception) {
            redirect.addFlashAttribute("errorMsg", exception.getMessage());
        } catch (Exception exception) {
            log.error("Failed to create schedule for doctor {}", id, exception);
            redirect.addFlashAttribute("errorMsg", "Could not save the schedule. Please try again.");
        }
        return "redirect:/admin/doctors/" + id + "/schedules";
    }

    @PostMapping("/doctors/{id}/schedules/{scheduleId}/quota")
    @PreAuthorize("hasAuthority('PERM_SCHEDULE_MANAGE')")
    public String updateDoctorScheduleQuota(@PathVariable Integer id,
                                            @PathVariable Integer scheduleId,
                                            @RequestParam(required = false) String quota,
                                            RedirectAttributes redirect) {
        try {
            doctorService.updateScheduleQuota(id, scheduleId, parseQuota(quota));
            redirect.addFlashAttribute("successMsg", "Schedule quota updated.");
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (IllegalArgumentException exception) {
            redirect.addFlashAttribute("errorMsg", exception.getMessage());
        } catch (Exception exception) {
            log.error("Failed to update quota for schedule {} and doctor {}", scheduleId, id, exception);
            redirect.addFlashAttribute("errorMsg", "Could not update the schedule quota. Please try again.");
        }
        return "redirect:/admin/doctors/" + id + "/schedules";
    }

    @PostMapping("/doctors/{id}/schedules/{scheduleId}/edit")
    @PreAuthorize("hasAuthority('PERM_SCHEDULE_MANAGE')")
    public String editDoctorSchedule(@PathVariable Integer id, @PathVariable Integer scheduleId,
                                     @RequestParam(required = false) String dayOfWeek,
                                     @RequestParam(required = false) String startTime,
                                     @RequestParam(required = false) String endTime,
                                     RedirectAttributes redirect) {
        try {
            doctorService.updateScheduleHours(id, scheduleId, parseDayOfWeek(dayOfWeek),
                    parseTime(startTime, "Start time"), parseTime(endTime, "End time"));
            redirect.addFlashAttribute("successMsg", "Doctor schedule updated.");
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(exception, log, "Could not update the schedule. Please try again."));
        }
        return "redirect:/admin/doctors/" + id + "/schedules";
    }

    @PostMapping("/doctors/{id}/schedules/copy")
    @PreAuthorize("hasAuthority('PERM_SCHEDULE_MANAGE')")
    public String copyDoctorScheduleHours(@PathVariable Integer id,
                                          @RequestParam(required = false) String sourceDay,
                                          @RequestParam(required = false) List<String> destinationDays,
                                          RedirectAttributes redirect) {
        try {
            List<DayOfWeek> days = destinationDays == null ? List.of()
                    : destinationDays.stream().map(this::parseDayOfWeek).toList();
            int copied = doctorService.copyScheduleHours(id, parseDayOfWeek(sourceDay), days);
            String message = switch (copied) {
                case 0 -> "The selected days already have those hours.";
                case 1 -> "Copied 1 time range.";
                default -> "Copied " + copied + " time ranges.";
            };
            redirect.addFlashAttribute("successMsg", message);
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(exception, log, "Could not copy the schedule. Please try again."));
        }
        return "redirect:/admin/doctors/" + id + "/schedules";
    }

    @PostMapping("/doctors/{id}/schedules/{scheduleId}/delete")
    @PreAuthorize("hasAuthority('PERM_SCHEDULE_MANAGE')")
    public String deleteDoctorSchedule(@PathVariable Integer id,
                                       @PathVariable Integer scheduleId,
                                       RedirectAttributes redirect) {
        try {
            doctorService.deleteSchedule(id, scheduleId);
            redirect.addFlashAttribute("successMsg", "Doctor schedule deleted.");
        } catch (SecurityException | ResponseStatusException exception) {
            throw exception;
        } catch (IllegalStateException exception) {
            redirect.addFlashAttribute("errorMsg", exception.getMessage());
        } catch (Exception exception) {
            log.error("Failed to delete schedule {} for doctor {}", scheduleId, id, exception);
            redirect.addFlashAttribute("errorMsg", "Could not delete the schedule. Please try again.");
        }
        return "redirect:/admin/doctors/" + id + "/schedules";
    }

    private DayOfWeek parseDayOfWeek(String value) {
        try {
            if (value == null || value.isBlank()) throw new IllegalArgumentException();
            return DayOfWeek.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Choose a valid day of the week.");
        }
    }

    private LocalTime parseTime(String value, String fieldName) {
        try {
            if (value == null || value.isBlank()) throw new DateTimeParseException("Time is required", "", 0);
            return LocalTime.parse(value.strip());
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(fieldName + " must use HH:mm or HH:mm:ss format.");
        }
    }

    private Integer parseQuota(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Integer.valueOf(value.strip());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Patients per time range must be a whole number between 1 and 500.");
        }
    }

    @PostMapping("/doctors/create")
    @PreAuthorize("hasAuthority('PERM_DOCTOR_MANAGE')")
    public String createDoctor(@Valid @ModelAttribute UserCreationForm form,
                               BindingResult bindingResult,
                               @RequestParam String specialization,
                               RedirectAttributes redirect) {
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.firstMessage(bindingResult));
            return "redirect:/admin/doctors";
        }

        Specialization doctorSpecialization;
        try {
            doctorSpecialization = Specialization.valueOf(specialization);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errorMsg", "Choose a valid specialization.");
            return "redirect:/admin/doctors";
        }

        try {
            doctorAccountService.createDoctorAccount(
                    form.name(), form.email(), form.password(), doctorSpecialization);
            redirect.addFlashAttribute("successMsg", "Doctor \"" + form.name() + "\" added with login account.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (DuplicateDoctorAccountException e) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.REGISTRATION_EMAIL_UNAVAILABLE);
        } catch (Exception e) {
            log.error("Failed to create doctor account", e);
            redirect.addFlashAttribute("errorMsg", "Something went wrong. Please try again.");
        }
        return "redirect:/admin/doctors";
    }

    @PostMapping("/doctors/{id}/toggle")
    @PreAuthorize("hasAuthority('PERM_DOCTOR_MANAGE')")
    public String toggleDoctor(@PathVariable Integer id, RedirectAttributes redirect) {
        doctorService.findById(id).ifPresent(d -> {
            d.setActive(!d.isActive());
            doctorService.update(d);
        });
        redirect.addFlashAttribute("successMsg", "Doctor status updated.");
        return "redirect:/admin/doctors";
    }

    @PostMapping("/doctors/{id}/delete")
    @PreAuthorize("hasAuthority('PERM_DOCTOR_MANAGE')")
    public String deleteDoctor(@PathVariable Integer id, RedirectAttributes redirect) {
        try {
            doctorService.deleteById(id);
            redirect.addFlashAttribute("successMsg", "Doctor removed.");
        } catch (SecurityException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(e, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/doctors";
    }

    // ── Medicine management ───────────────────────────────────────────────────
    @GetMapping("/medicines")
    public String medicines(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("medicines", medicineService.findAll());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/medicines";
    }

    @PostMapping("/medicines/create")
    @PreAuthorize("hasAuthority('PERM_MEDICINE_MANAGE')")
    public String createMedicine(@RequestParam String name,
                                 @RequestParam String unit,
                                 @RequestParam String price,
                                 @RequestParam Integer stock,
                                 RedirectAttributes redirect) {
        Medicine medicine = Medicine.builder()
                .name(name)
                .unit(unit)
                .price(new java.math.BigDecimal(price))
                .stock(stock)
                .build();
        medicineService.save(medicine);
        redirect.addFlashAttribute("successMsg", "Medicine added.");
        return "redirect:/admin/medicines";
    }

    @PostMapping("/medicines/{id}/delete")
    @PreAuthorize("hasAuthority('PERM_MEDICINE_MANAGE')")
    public String deleteMedicine(@PathVariable Integer id, RedirectAttributes redirect) {
        medicineService.deleteById(id);
        redirect.addFlashAttribute("successMsg", "Medicine deleted.");
        return "redirect:/admin/medicines";
    }

    @PostMapping("/medicines/{id}/stock")
    @PreAuthorize("hasAuthority('PERM_MEDICINE_MANAGE')")
    public String updateStock(@PathVariable Integer id,
                              @RequestParam Integer stock,
                              RedirectAttributes redirect) {
        medicineService.findById(id).ifPresent(m -> {
            m.setStock(stock);
            medicineService.update(m);
        });
        redirect.addFlashAttribute("successMsg", "Stock updated.");
        return "redirect:/admin/medicines";
    }
}
