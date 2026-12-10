package org.example.clinic.service;

import org.example.clinic.dao.UserDao;
import org.example.clinic.entity.Role;
import org.example.clinic.entity.User;
import org.example.clinic.factory.UserFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * UserServiceImpl — uses UserFactory (Factory Pattern) for user creation.
 */
@Service
public class UserServiceImpl implements UserService {

    private final UserDao userDao;
    private final PasswordEncoder passwordEncoder;

    public UserServiceImpl(UserDao userDao, PasswordEncoder passwordEncoder) {
        this.userDao = userDao;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public User register(String name, String email, String rawPassword, String roleStr) {
        if (userDao.existsByEmail(email)) {
            throw new IllegalArgumentException("Email already registered: " + email);
        }
        Role role = Role.valueOf(roleStr.toUpperCase());
        String hashed = passwordEncoder.encode(rawPassword);
        // Factory Pattern — delegate object creation to UserFactory
        User user = UserFactory.createUser(name, email, hashed, role);
        userDao.save(user);
        return user;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return userDao.findByEmail(email);
    }

    @Override
    public Optional<User> findById(Integer id) {
        return userDao.findById(id);
    }

    @Override
    public List<User> findAll() {
        return userDao.findAll();
    }

    @Override
    public void update(User user) {
        userDao.update(user);
    }

    @Override
    public void deleteById(Integer id) {
        userDao.deleteById(id);
    }

    @Override
    public boolean emailExists(String email) {
        return userDao.existsByEmail(email);
    }

    @Override
    public void updateProfile(Integer userId, String name, String email, String newRawPassword) {
        User user = userDao.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));

        // Check email uniqueness only if it changed
        if (!user.getEmail().equalsIgnoreCase(email) && userDao.existsByEmail(email)) {
            throw new IllegalArgumentException("Email already in use: " + email);
        }

        user.setName(name);
        user.setEmail(email);

        // Only update password if a new one was provided
        if (newRawPassword != null && !newRawPassword.isBlank()) {
            user.setPassword(passwordEncoder.encode(newRawPassword));
        }

        userDao.update(user);
    }
}
