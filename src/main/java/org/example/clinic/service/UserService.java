package org.example.clinic.service;

import org.example.clinic.entity.User;

import java.util.List;
import java.util.Optional;

public interface UserService {
    User register(String name, String email, String rawPassword, String role);
    Optional<User> findByEmail(String email);
    Optional<User> findById(Integer id);
    List<User> findAll();
    void update(User user);
    void deleteById(Integer id);
    boolean emailExists(String email);
    /** Update name/email and optionally password (pass null or blank to keep current). */
    void updateProfile(Integer userId, String name, String email, String newRawPassword);
}
