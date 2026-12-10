package org.example.clinic.service;

import org.example.clinic.dao.TransactionDao;
import org.example.clinic.entity.Transaction;
import org.example.clinic.entity.TransactionItem;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** Read access for legacy transaction records. New payments use PaymentOrderService. */
@Service
public class TransactionServiceImpl implements TransactionService {
    private final TransactionDao transactionDao;

    public TransactionServiceImpl(TransactionDao transactionDao) {
        this.transactionDao = transactionDao;
    }

    @Override
    public Optional<Transaction> findById(Integer id) {
        return transactionDao.findById(id);
    }

    @Override
    public List<Transaction> findAll() {
        return transactionDao.findAll();
    }

    @Override
    public List<Transaction> findByPatientId(Integer patientId) {
        return transactionDao.findByPatientId(patientId);
    }

    @Override
    public List<TransactionItem> findItemsByTransactionId(Integer transactionId) {
        return transactionDao.findById(transactionId).map(Transaction::getItems).orElse(List.of());
    }
}
