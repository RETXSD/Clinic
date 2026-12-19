package org.example.clinic.controller;

import org.example.clinic.service.NotificationService;
import org.example.clinic.service.PaymentCallbackQueryService;
import org.example.clinic.service.UserService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/admin/payment-callbacks")
public class PaymentCallbackAuditController {
    private final PaymentCallbackQueryService callbackQueryService;
    private final UserService userService;
    private final NotificationService notificationService;

    public PaymentCallbackAuditController(PaymentCallbackQueryService callbackQueryService,
                                          UserService userService,
                                          NotificationService notificationService) {
        this.callbackQueryService = callbackQueryService;
        this.userService = userService;
        this.notificationService = notificationService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_PAYMENT_AUDIT_VIEW')")
    public String page(@AuthenticationPrincipal UserDetails principal, Model model) {
        var user = userService.findByEmail(principal.getUsername()).orElseThrow();
        model.addAttribute("user", user);
        model.addAttribute("unreadCount", notificationService.countUnread(user.getId()));
        model.addAttribute("callbacks", callbackQueryService.findLatest());
        return "admin/payment-callbacks";
    }
}
