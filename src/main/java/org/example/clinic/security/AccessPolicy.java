package org.example.clinic.security;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.PaymentOrderService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

@Component("access")
public class AccessPolicy {
    private final AppointmentService appointmentService;
    private final DoctorService doctorService;
    private final PaymentOrderService paymentOrderService;

    public AccessPolicy(AppointmentService appointmentService,
                        DoctorService doctorService,
                        PaymentOrderService paymentOrderService) {
        this.appointmentService = appointmentService;
        this.doctorService = doctorService;
        this.paymentOrderService = paymentOrderService;
    }

    public boolean canCancelAppointment(Integer appointmentId, Authentication authentication) {
        if (hasPermission(authentication, Permission.APPOINTMENT_CANCEL_ANY)) return true;
        if (!hasPermission(authentication, Permission.APPOINTMENT_CANCEL_OWN)) return false;

        return appointmentService.findById(appointmentId)
                .map(appointment -> belongsToCurrentUser(appointment, authentication))
                .orElse(true);
    }

    public boolean canAccessRecord(Integer appointmentId, Authentication authentication) {
        if (!hasPermission(authentication, Permission.RECORD_WRITE_ASSIGNED)) return false;
        return appointmentService.findById(appointmentId)
                .map(appointment -> isAssignedDoctor(appointment, authentication))
                .orElse(true);
    }

    public boolean canPayOrder(Integer orderId, Authentication authentication) {
        if (!hasPermission(authentication, Permission.PAYMENT_OWN)) return false;
        return paymentOrderService.findOrderIfPresent(orderId)
                .map(order -> belongsToCurrentUser(order, authentication))
                .orElse(true);
    }

    private boolean belongsToCurrentUser(Appointment appointment, Authentication authentication) {
        Integer userId = principalId(authentication);
        return userId != null && userId.equals(appointment.getPatientId());
    }

    private boolean belongsToCurrentUser(PaymentOrder order, Authentication authentication) {
        Integer userId = principalId(authentication);
        return userId != null && userId.equals(order.getPatientId());
    }

    private boolean isAssignedDoctor(Appointment appointment, Authentication authentication) {
        Integer userId = principalId(authentication);
        if (userId == null) return false;
        Doctor doctor = doctorService.findByUserId(userId).orElse(null);
        return doctor != null && doctor.getId().equals(appointment.getDoctorId());
    }

    private boolean hasPermission(Authentication authentication, Permission permission) {
        if (authentication == null || !authentication.isAuthenticated()) return false;
        String required = "PERM_" + permission.name();
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(required::equals);
    }

    private Integer principalId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof ClinicPrincipal principal) {
            return principal.getId();
        }
        return null;
    }
}
