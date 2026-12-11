package org.example.clinic.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.example.clinic.entity.User;
import org.example.clinic.service.AppointmentSlotService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.LocalTime;

@Controller
@RequestMapping("/admin/appointment-slots")
public class AppointmentSlotController {
    private static final Logger log = LoggerFactory.getLogger(AppointmentSlotController.class);

    private final AppointmentSlotService slotService;
    private final UserService userService;
    private final NotificationService notificationService;

    public AppointmentSlotController(AppointmentSlotService slotService, UserService userService,
                                     NotificationService notificationService) {
        this.slotService = slotService;
        this.userService = userService;
        this.notificationService = notificationService;
    }

    @GetMapping
    public String page(@AuthenticationPrincipal UserDetails principal, Model model) {
        User user = userService.findByEmail(principal.getUsername()).orElseThrow();
        model.addAttribute("user", user);
        model.addAttribute("slots", slotService.findAll());
        model.addAttribute("minDate", LocalDate.now());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/appointment-slots";
    }

    @PostMapping("/new")
    public String create(@RequestParam String date,
                         @RequestParam String startTime,
                         @RequestParam String endTime,
                         @RequestParam Integer quota,
                         RedirectAttributes redirect) {
        try {
            slotService.create(LocalDate.parse(date), LocalTime.parse(startTime), LocalTime.parse(endTime), quota);
            redirect.addFlashAttribute("successMsg", "Appointment slot created.");
        } catch (SecurityException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(ex, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/appointment-slots";
    }

    @PostMapping("/{id}/quota")
    public String updateQuota(@PathVariable Integer id, @RequestParam Integer quota,
                              RedirectAttributes redirect) {
        try {
            slotService.updateQuota(id, quota);
            redirect.addFlashAttribute("successMsg", "Slot quota updated.");
        } catch (SecurityException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(ex, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/appointment-slots";
    }

    @PostMapping("/{id}/toggle")
    public String toggle(@PathVariable Integer id, @RequestParam boolean active,
                         RedirectAttributes redirect) {
        try {
            slotService.setActive(id, active);
            redirect.addFlashAttribute("successMsg", active ? "Slot activated." : "Slot hidden from new bookings.");
        } catch (SecurityException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(ex, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/appointment-slots";
    }
}
