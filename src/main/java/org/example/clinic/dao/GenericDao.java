package org.example.clinic.dao;

import java.util.List;
import java.util.Optional;

/**
 * Generic DAO interface — DAO Design Pattern.
 *
 * All DAOs extend this contract to ensure consistency
 * across every data access class in the system.
 *
 * @param <T>  Entity type
 * @param <ID> Primary key type
 */
public interface GenericDao<T, ID> {
    void save(T entity);
    void update(T entity);
    void deleteById(ID id);
    Optional<T> findById(ID id);
    List<T> findAll();
}
