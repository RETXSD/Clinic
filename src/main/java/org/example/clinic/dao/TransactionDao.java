package org.example.clinic.dao;

import org.example.clinic.entity.Transaction;

import java.util.List;

/**
 * TransactionDao — DAO Pattern interface.
 */
public interface TransactionDao extends GenericDao<Transaction, Integer> {
    List<Transaction> findByPatientId(Integer patientId);
    List<Transaction> findByReceptionistId(Integer receptionistId);
}
