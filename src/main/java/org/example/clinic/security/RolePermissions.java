package org.example.clinic.security;

import org.example.clinic.entity.Role;

import java.util.Map;
import java.util.Set;

/**
 * Explicit least-privilege role map. URL roles remain the first access layer;
 * permissions authorize individual actions, and ownership policies narrow
 * actions that are restricted to a patient's, doctor's, or staff member's scope.
 */
public final class RolePermissions {
    private static final Set<Permission> ADMINISTRATION = Set.of(
            Permission.USER_MANAGE,
            Permission.DOCTOR_MANAGE,
            Permission.SCHEDULE_MANAGE,
            Permission.TIME_OFF_MANAGE,
            Permission.MEDICINE_MANAGE,
            Permission.SERVICE_MANAGE,
            Permission.SERVICE_PRICE_EDIT);

    private static final Map<Role, Set<Permission>> PERMISSIONS = Map.of(
            Role.ADMIN, union(ADMINISTRATION, Set.of(Permission.PROFILE_EDIT_OWN, Permission.PAYMENT_AUDIT_VIEW)),
            Role.RECEPTIONIST, Set.of(
                    Permission.APPOINTMENT_CANCEL_ANY,
                    Permission.QUEUE_MANAGE,
                    Permission.PRESCRIPTION_PROCESS,
                    Permission.TRANSACTION_VIEW,
                    Permission.REFUND_PROCESS,
                    Permission.PROFILE_EDIT_OWN),
            Role.DOCTOR, Set.of(
                    Permission.RECORD_WRITE_ASSIGNED,
                    Permission.PROFILE_EDIT_OWN),
            Role.PATIENT, Set.of(
                    Permission.APPOINTMENT_BOOK,
                    Permission.APPOINTMENT_CANCEL_OWN,
                Permission.APPOINTMENT_RESCHEDULE_OWN,
                    Permission.TRANSACTION_VIEW,
                    Permission.PAYMENT_OWN,
                    Permission.ASSISTANT_USE,
                    Permission.PROFILE_EDIT_OWN));

    private RolePermissions() {}

    public static Set<Permission> forRole(Role role) {
        return PERMISSIONS.getOrDefault(role, Set.of());
    }

    public static Map<Role, Set<Permission>> all() {
        return PERMISSIONS;
    }

    private static Set<Permission> union(Set<Permission> first, Set<Permission> second) {
        java.util.EnumSet<Permission> result = java.util.EnumSet.copyOf(first);
        result.addAll(second);
        return Set.copyOf(result);
    }
}
