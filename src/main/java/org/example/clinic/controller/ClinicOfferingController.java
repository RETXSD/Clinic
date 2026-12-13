package org.example.clinic.controller;

import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.entity.Specialization;
import org.example.clinic.entity.User;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.NotificationService;
import org.example.clinic.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;

@Controller
@RequestMapping("/admin/services")
public class ClinicOfferingController {
    private static final Logger log = LoggerFactory.getLogger(ClinicOfferingController.class);

    private final ClinicOfferingService offeringService;
    private final UserService userService;
    private final NotificationService notificationService;

    public ClinicOfferingController(ClinicOfferingService offeringService, UserService userService,
                                    NotificationService notificationService) {
        this.offeringService = offeringService;
        this.userService = userService;
        this.notificationService = notificationService;
    }

    @GetMapping
    public String page(@AuthenticationPrincipal UserDetails principal, Model model) {
        User user = userService.findByEmail(principal.getUsername()).orElseThrow();
        model.addAttribute("user", user);
        model.addAttribute("offerings", offeringService.findAll());
        model.addAttribute("types", AppointmentType.values());
        model.addAttribute("specializations", Specialization.values());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/services";
    }

    @GetMapping("/{id}/edit")
    public String editPage(@PathVariable Integer id,
                           @AuthenticationPrincipal UserDetails principal, Model model) {
        User user = userService.findByEmail(principal.getUsername()).orElseThrow();
        ClinicOffering offering = offeringService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("user", user);
        model.addAttribute("offering", offering);
        model.addAttribute("specializations", Specialization.values());
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        return "admin/service-edit";
    }

    @PostMapping("/{id}/edit")
    @PreAuthorize("hasAuthority('PERM_SERVICE_MANAGE')")
    public String update(@PathVariable Integer id,
                         @RequestParam String code,
                         @RequestParam String name,
                         @RequestParam String type,
                         @RequestParam(required = false) String specialization,
                         @RequestParam(required = false) String description,
                         @RequestParam BigDecimal price,
                         @RequestParam Integer durationMinutes,
                         RedirectAttributes redirect) {
        try {
            ClinicOffering offering = offeringService.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Service offering not found."));
            AppointmentType serviceType = AppointmentType.valueOf(type);
            Specialization spec = parseSpecialization(specialization);
            validateOffering(code, name, serviceType, spec, price, durationMinutes);

            offering.setCode(code.trim().toUpperCase());
            offering.setName(name.trim());
            offering.setType(serviceType);
            offering.setSpecialization(spec);
            offering.setDescription(description == null || description.isBlank() ? null : description.trim());
            offering.setPrice(price.setScale(0));
            offering.setDurationMinutes(durationMinutes);
            offeringService.update(offering);
            redirect.addFlashAttribute("successMsg", "Service updated. Existing appointments keep their saved service and price.");
        } catch (SecurityException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(ex, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/services";
    }

    @PostMapping("/new")
    @PreAuthorize("hasAuthority('PERM_SERVICE_MANAGE')")
    public String create(@RequestParam String code, @RequestParam String name, @RequestParam String type,
                         @RequestParam(required = false) String specialization,
                         @RequestParam(required = false) String description,
                         @RequestParam BigDecimal price, @RequestParam(defaultValue = "30") Integer durationMinutes,
                         RedirectAttributes redirect) {
        try {
            AppointmentType serviceType = AppointmentType.valueOf(type);
            Specialization spec = parseSpecialization(specialization);
            validateOffering(code, name, serviceType, spec, price, durationMinutes);
            offeringService.save(ClinicOffering.builder().code(code).name(name).type(serviceType)
                    .specialization(spec).description(description).price(price.setScale(0))
                    .durationMinutes(durationMinutes).active(true).build());
            redirect.addFlashAttribute("successMsg", "Service offering created.");
        } catch (SecurityException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(ex, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/services";
    }

    @PostMapping("/{id}/price")
    @PreAuthorize("hasAuthority('PERM_SERVICE_PRICE_EDIT')")
    public String updatePrice(@PathVariable Integer id, @RequestParam BigDecimal price, RedirectAttributes redirect) {
        try {
            if (price.signum() <= 0 || price.stripTrailingZeros().scale() > 0) throw new IllegalArgumentException("Price must be a whole Rupiah amount greater than zero.");
            ClinicOffering offering = offeringService.findById(id).orElseThrow(() -> new IllegalArgumentException("Service offering not found."));
            offering.setPrice(price.setScale(0));
            offeringService.update(offering);
            redirect.addFlashAttribute("successMsg", "Service price updated. Existing appointments keep their price snapshot.");
        } catch (SecurityException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            redirect.addFlashAttribute("errorMsg",
                    FlashMessages.userMessage(ex, log, FlashMessages.GENERIC_FALLBACK));
        }
        return "redirect:/admin/services";
    }

    @PostMapping("/{id}/toggle")
    @PreAuthorize("hasAuthority('PERM_SERVICE_MANAGE')")
    public String toggle(@PathVariable Integer id, @RequestParam boolean active, RedirectAttributes redirect) {
        offeringService.setActive(id, active);
        redirect.addFlashAttribute("successMsg", active ? "Service offering activated." : "Service offering hidden from new bookings.");
        return "redirect:/admin/services";
    }

    private void validateOffering(String code, String name, AppointmentType type, Specialization spec,
                                  BigDecimal price, Integer duration) {
        if (code == null || !code.trim().matches("[A-Za-z0-9_-]{2,40}")) throw new IllegalArgumentException("Code must use 2–40 letters, numbers, dashes, or underscores.");
        if (name == null || name.isBlank() || name.length() > 150) throw new IllegalArgumentException("Enter a service name (up to 150 characters).");
        if (spec == null) throw new IllegalArgumentException("Choose a specialization for this service offering.");
        if (price == null || price.signum() <= 0 || price.stripTrailingZeros().scale() > 0) throw new IllegalArgumentException("Price must be a whole Rupiah amount greater than zero.");
        if (duration == null || duration < 10 || duration > 480) throw new IllegalArgumentException("Duration must be between 10 and 480 minutes.");
    }

    private Specialization parseSpecialization(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Choose a specialization for this service offering.");
        }
        try {
            return Specialization.valueOf(value.strip());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Choose a valid specialization.");
        }
    }
}
