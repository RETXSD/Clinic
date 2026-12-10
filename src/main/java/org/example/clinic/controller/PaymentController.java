package org.example.clinic.controller;

import org.example.clinic.service.PaymentOrderService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

@RestController
@RequestMapping("/api/midtrans")
public class PaymentController {
    private final PaymentOrderService paymentOrderService;

    public PaymentController(PaymentOrderService paymentOrderService) {
        this.paymentOrderService = paymentOrderService;
    }

    @PostMapping("/notifications")
    public ResponseEntity<String> notification(@RequestBody PaymentOrderService.MidtransNotification notification) {
        try {
            paymentOrderService.handleNotification(notification);
            return ResponseEntity.ok("OK");
        } catch (SecurityException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body("Invalid payment notification");
        } catch (RestClientException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Payment status verification temporarily unavailable");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Payment notification processing failed");
        }
    }
}
