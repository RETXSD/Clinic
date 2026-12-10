package org.example.clinic.dao;

import org.example.clinic.entity.User;

import java.util.Optional;

/**
 * UserDao — DAO Pattern interface for User data access.
 */
public interface UserDao extends GenericDao<User, Integer> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);
}
