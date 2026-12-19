package org.example.clinic.controller;

import jakarta.validation.Valid;
import org.example.clinic.config.SecurityConfig;
import org.example.clinic.controller.form.UserCreationForm;
import org.example.clinic.controller.form.UserFormErrors;
import org.example.clinic.service.UserService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * AuthController — handles login, registration, and logout pages.
 */
@Controller
public class AuthController {

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    // ── Root redirect ─────────────────────────────────────────────────────────
    @GetMapping("/")
    public String root(Authentication authentication) {
        return authentication == null ? "redirect:/login" : "redirect:" + SecurityConfig.dashboardPath(authentication);
    }

    // ── Login ─────────────────────────────────────────────────────────────────
    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) String error,
                            @RequestParam(required = false) String logout,
                            Authentication authentication, Model model) {
        if (authentication != null) return "redirect:" + SecurityConfig.dashboardPath(authentication);
        if (error != null)  model.addAttribute("errorMsg",  "Invalid email or password.");
        if (logout != null) model.addAttribute("logoutMsg", "You have been logged out.");
        return "auth/login";
    }

    // ── Register ──────────────────────────────────────────────────────────────
    @GetMapping("/register")
    public String registerPage() {
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute UserCreationForm form,
                           BindingResult bindingResult,
                           RedirectAttributes redirect) {
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.firstMessage(bindingResult));
            return "redirect:/register";
        }

        try {
            userService.register(form.name(), form.email(), form.password(), "PATIENT");
            redirect.addFlashAttribute("successMsg", "Registration successful! Please login.");
            return "redirect:/login";
        } catch (IllegalArgumentException | DataIntegrityViolationException e) {
            redirect.addFlashAttribute("errorMsg", UserFormErrors.REGISTRATION_EMAIL_UNAVAILABLE);
            return "redirect:/register";
        }
    }

    // ── Error pages ───────────────────────────────────────────────────────────
    @GetMapping("/error/403")
    public String accessDenied() {
        return "error/403";
    }
}
