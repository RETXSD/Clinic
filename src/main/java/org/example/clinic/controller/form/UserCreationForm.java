package org.example.clinic.controller.form;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.nio.charset.StandardCharsets;

public record UserCreationForm(
        @NotBlank(message = "Name is required.")
        String name,
        @NotBlank(message = "Email is required.")
        @Email(message = "Enter a valid email address.")
        String email,
        @NotBlank(message = "Password is required.")
        String password) {

    public UserCreationForm {
        name = trim(name);
        email = trim(email);
    }

    @AssertTrue(message = "Name must be between 2 and 100 characters.")
    public boolean isNameLengthValid() {
        return name == null || characterCount(name) >= 2 && characterCount(name) <= 100;
    }

    @AssertTrue(message = "Email must be 100 characters or fewer.")
    public boolean isEmailLengthValid() {
        return email == null || characterCount(email) <= 100;
    }

    @AssertTrue(message = "Password must be at least 8 characters.")
    public boolean isPasswordLongEnough() {
        return password == null || characterCount(password) >= 8;
    }

    @AssertTrue(message = "Password must be no more than 72 bytes in UTF-8.")
    public boolean isPasswordWithinBcryptLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static String trim(String value) {
        return value == null ? null : value.strip();
    }

    private static int characterCount(String value) {
        return value.codePointCount(0, value.length());
    }
}
