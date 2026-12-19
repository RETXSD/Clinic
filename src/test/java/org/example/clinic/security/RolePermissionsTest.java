package org.example.clinic.security;

import org.example.clinic.entity.Role;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RolePermissionsTest {
    @Test
    void everyRoleHasExactlyItsExplicitLeastPrivilegeSet() {
        assertThat(RolePermissions.all()).containsOnlyKeys(Role.ADMIN, Role.RECEPTIONIST, Role.DOCTOR, Role.PATIENT);
        assertThat(RolePermissions.forRole(Role.ADMIN)).containsExactlyInAnyOrder(
                Permission.USER_MANAGE, Permission.DOCTOR_MANAGE, Permission.SCHEDULE_MANAGE,
                Permission.TIME_OFF_MANAGE, Permission.MEDICINE_MANAGE, Permission.SERVICE_MANAGE, Permission.SERVICE_PRICE_EDIT,
                Permission.PROFILE_EDIT_OWN, Permission.PAYMENT_AUDIT_VIEW);
        assertThat(RolePermissions.forRole(Role.RECEPTIONIST)).containsExactlyInAnyOrder(
                Permission.APPOINTMENT_CANCEL_ANY, Permission.QUEUE_MANAGE, Permission.PRESCRIPTION_PROCESS,
                Permission.TRANSACTION_VIEW, Permission.REFUND_PROCESS, Permission.PROFILE_EDIT_OWN);
        assertThat(RolePermissions.forRole(Role.DOCTOR)).containsExactlyInAnyOrder(
                Permission.RECORD_WRITE_ASSIGNED, Permission.PROFILE_EDIT_OWN);
        assertThat(RolePermissions.forRole(Role.PATIENT)).containsExactlyInAnyOrder(
                Permission.APPOINTMENT_BOOK, Permission.APPOINTMENT_CANCEL_OWN,
                Permission.APPOINTMENT_RESCHEDULE_OWN, Permission.TRANSACTION_VIEW,
                Permission.PAYMENT_OWN, Permission.ASSISTANT_USE, Permission.PROFILE_EDIT_OWN);

        assertThat(RolePermissions.forRole(Role.ADMIN)).doesNotContain(
                Permission.RECORD_WRITE_ASSIGNED, Permission.QUEUE_MANAGE,
                Permission.PRESCRIPTION_PROCESS, Permission.APPOINTMENT_CANCEL_ANY);
        Set<Permission> administration = Set.of(Permission.USER_MANAGE, Permission.DOCTOR_MANAGE,
                Permission.SCHEDULE_MANAGE, Permission.TIME_OFF_MANAGE, Permission.MEDICINE_MANAGE, Permission.SERVICE_MANAGE,
                Permission.SERVICE_PRICE_EDIT);
        for (Role role : Set.of(Role.RECEPTIONIST, Role.DOCTOR, Role.PATIENT)) {
            assertThat(RolePermissions.forRole(role)).doesNotContainAnyElementsOf(administration);
        }
    }
}
