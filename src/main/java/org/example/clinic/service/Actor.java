package org.example.clinic.service;

public record Actor(Role role, Integer userId) {
    public Actor {
        if (role == null) throw new IllegalArgumentException("Actor role is required.");
        if (role != Role.SYSTEM && userId == null) {
            throw new IllegalArgumentException("An actor id is required for a user action.");
        }
    }

    public enum Role {
        PATIENT,
        RECEPTIONIST,
        SYSTEM
    }
}
