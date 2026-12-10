package org.example.clinic.service;

import org.example.clinic.entity.Transaction;
import org.example.clinic.entity.TransactionItem;

import java.util.List;
import java.util.Optional;

public interface TransactionService {
    Optional<Transaction> findById(Integer id);
    List<Transaction> findAll();
    List<Transaction> findByPatientId(Integer patientId);
    List<TransactionItem> findItemsByTransactionId(Integer transactionId);
}
