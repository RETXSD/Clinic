package org.example.clinic.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice(assignableTypes = PatientController.class)
public class PatientPaymentNoticeAdvice {
    private final String midtransMode;

    public PatientPaymentNoticeAdvice(@Value("${midtrans.mode:sandbox}") String midtransMode) {
        this.midtransMode = midtransMode;
    }

    @ModelAttribute
    public void addPaymentMode(Model model) {
        model.addAttribute("sandboxPayments", !"production".equalsIgnoreCase(midtransMode));
    }
}
