package org.example.clinic.security;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.Role;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.DoctorService;
import org.example.clinic.service.PaymentOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccessPolicyTest {
    private AppointmentService appointmentService;
    private DoctorService doctorService;
    private PaymentOrderService paymentOrderService;
    private AccessPolicy accessPolicy;

    @BeforeEach
    void setUp() {
        appointmentService = mock(AppointmentService.class);
        doctorService = mock(DoctorService.class);
        paymentOrderService = mock(PaymentOrderService.class);
        accessPolicy = new AccessPolicy(appointmentService, doctorService, paymentOrderService);
    }

    @Test
    void patientCanCancelOwnAppointmentButNotAnotherPatients() {
        when(appointmentService.findById(10)).thenReturn(Optional.of(Appointment.builder().id(10).patientId(7).build()));
        when(appointmentService.findById(11)).thenReturn(Optional.of(Appointment.builder().id(11).patientId(8).build()));

        assertThat(accessPolicy.canCancelAppointment(10, authentication(7, Role.PATIENT))).isTrue();
        assertThat(accessPolicy.canCancelAppointment(11, authentication(7, Role.PATIENT))).isFalse();
    }

    @Test
    void receptionistCanCancelAnyAppointmentByPermission() {
        assertThat(accessPolicy.canCancelAppointment(10, authentication(9, Role.RECEPTIONIST))).isTrue();
    }

    @Test
    void doctorCanAccessOnlyAssignedAppointments() {
        when(appointmentService.findById(10)).thenReturn(Optional.of(Appointment.builder().id(10).doctorId(20).build()));
        when(appointmentService.findById(11)).thenReturn(Optional.of(Appointment.builder().id(11).doctorId(21).build()));
        when(doctorService.findByUserId(7)).thenReturn(Optional.of(Doctor.builder().id(20).build()));

        assertThat(accessPolicy.canAccessRecord(10, authentication(7, Role.DOCTOR))).isTrue();
        assertThat(accessPolicy.canAccessRecord(11, authentication(7, Role.DOCTOR))).isFalse();
    }

    @Test
    void missingResourcesPassPolicySoEndpointCanReturnNotFound() {
        when(appointmentService.findById(404)).thenReturn(Optional.empty());
        when(paymentOrderService.findOrderIfPresent(404)).thenReturn(Optional.empty());

        assertThat(accessPolicy.canCancelAppointment(404, authentication(7, Role.PATIENT))).isTrue();
        assertThat(accessPolicy.canAccessRecord(404, authentication(7, Role.DOCTOR))).isTrue();
        assertThat(accessPolicy.canPayOrder(404, authentication(7, Role.PATIENT))).isTrue();
    }

    @Test
    void patientCanPayOnlyTheirOwnOrder() {
        when(paymentOrderService.findOrderIfPresent(10))
                .thenReturn(Optional.of(PaymentOrder.builder().id(10).patientId(7).build()));
        when(paymentOrderService.findOrderIfPresent(11))
                .thenReturn(Optional.of(PaymentOrder.builder().id(11).patientId(8).build()));

        assertThat(accessPolicy.canPayOrder(10, authentication(7, Role.PATIENT))).isTrue();
        assertThat(accessPolicy.canPayOrder(11, authentication(7, Role.PATIENT))).isFalse();
    }

    private UsernamePasswordAuthenticationToken authentication(int id, Role role) {
        ClinicPrincipal principal = new ClinicPrincipal(id, "unused@example.invalid", "unused",
                List.of(() -> "ROLE_" + role.name()));
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
    }
}
