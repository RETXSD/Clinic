package org.example.clinic.factory;

import org.example.clinic.entity.Role;
import org.example.clinic.entity.User;

/**
 * UserFactory — Factory Design Pattern.
 *
 * Creates a User entity pre-configured based on the given role.
 * This separates object creation logic from the service layer,
 * making it easy to add role-specific initialisation in one place.
 */
public class UserFactory {

    // Prevent instantiation — all methods are static
    private UserFactory() {}

    /**
     * Factory method: creates a new User with the given parameters.
     * Role-specific defaults can be applied here as requirements evolve.
     *
     * @param name     Full name
     * @param email    Login email (must be unique)
     * @param password BCrypt-hashed password string
     * @param role     One of ADMIN, RECEPTIONIST, PATIENT, DOCTOR
     * @return         A populated User entity (not yet persisted)
     */
    public static User createUser(String name, String email, String password, Role role) {
        return switch (role) {
            case ADMIN -> User.builder()
                    .name(name)
                    .email(email)
                    .password(password)
                    .role(Role.ADMIN)
                    .build();

            case RECEPTIONIST -> User.builder()
                    .name(name)
                    .email(email)
                    .password(password)
                    .role(Role.RECEPTIONIST)
                    .build();

            case PATIENT -> User.builder()
                    .name(name)
                    .email(email)
                    .password(password)
                    .role(Role.PATIENT)
                    .build();

            case DOCTOR -> User.builder()
                    .name(name)
                    .email(email)
                    .password(password)
                    .role(Role.DOCTOR)
                    .build();
        };
    }
}
