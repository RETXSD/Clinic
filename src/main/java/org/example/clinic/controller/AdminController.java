package org.example.clinic.controller;

import jakarta.validation.Valid;
import org.example.clinic.controller.form.UserCreationForm;
import org.example.clinic.controller.form.UserFormErrors;
import org.example.clinic.entity.*;
import org.example.clinic.service.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * AdminController — full system administration.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private final UserService userService;
    private final DoctorService doctorService;
    private final MedicineService medicineService;
    private final AppointmentService appointmentService;
    private final NotificationService notificationService;

    public AdminController(UserService userService,
                           DoctorService doctorService,
                           MedicineService medicineService,
                           AppointmentService appointmentService,
                           NotificationService notificationService) {
        this.userService = userService;
        this.doctorService = doctorService;
        this.medicineService = medicineService;
        this.appointmentService = appointmentService;
        this.notificationService = notificationService;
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
        } catch (IllegalArgumentException | DataIntegrityViolationException e) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.REGISTRATION_EMAIL_UNAVAILABLE);
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/delete")
    public String deleteUser(@PathVariable Integer id, RedirectAttributes redirect) {
        userService.deleteById(id);
        redirect.addFlashAttribute("successMsg", "User deleted.");
        return "redirect:/admin/users";
    }

    // ── Doctor management ─────────────────────────────────────────────────────
    @GetMapping("/doctors")
    public String doctors(@AuthenticationPrincipal UserDetails ud, Model model) {
        User user = currentUser(ud);
        model.addAttribute("user", user);
        model.addAttribute("doctors", doctorService.findAll());
        model.addAttribute("specializations", Specialization.values());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/doctors";
    }

    @PostMapping("/doctors/create")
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
            userService.register(form.name(), form.email(), form.password(), "DOCTOR");
        } catch (IllegalArgumentException | DataIntegrityViolationException e) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.REGISTRATION_EMAIL_UNAVAILABLE);
            return "redirect:/admin/doctors";
        }

        try {
            Integer userId = userService.findByEmail(form.email())
                    .orElseThrow(() -> new IllegalStateException("User not found after creation"))
                    .getId();

            Doctor doctor = Doctor.builder()
                    .userId(userId)
                    .name(form.name())
                    .specialization(doctorSpecialization)
                    .active(true)
                    .build();
            doctorService.save(doctor);
            redirect.addFlashAttribute("successMsg", "Doctor \"" + form.name() + "\" added with login account.");
        } catch (Exception e) {
            redirect.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/doctors";
    }

    @PostMapping("/doctors/{id}/toggle")
    public String toggleDoctor(@PathVariable Integer id, RedirectAttributes redirect) {
        doctorService.findById(id).ifPresent(d -> {
            d.setActive(!d.isActive());
            doctorService.update(d);
        });
        redirect.addFlashAttribute("successMsg", "Doctor status updated.");
        return "redirect:/admin/doctors";
    }

    @PostMapping("/doctors/{id}/delete")
    public String deleteDoctor(@PathVariable Integer id, RedirectAttributes redirect) {
        doctorService.deleteById(id);
        redirect.addFlashAttribute("successMsg", "Doctor removed.");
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
    public String deleteMedicine(@PathVariable Integer id, RedirectAttributes redirect) {
        medicineService.deleteById(id);
        redirect.addFlashAttribute("successMsg", "Medicine deleted.");
        return "redirect:/admin/medicines";
    }

    @PostMapping("/medicines/{id}/stock")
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
