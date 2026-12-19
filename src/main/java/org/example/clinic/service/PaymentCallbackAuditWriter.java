package org.example.clinic.service;

import org.example.clinic.dao.PaymentCallbackDao;
import org.example.clinic.entity.PaymentCallback;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentCallbackAuditWriter {
    private final PaymentCallbackDao callbackDao;

    public PaymentCallbackAuditWriter(PaymentCallbackDao callbackDao) {
        this.callbackDao = callbackDao;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(PaymentCallback callback) {
        callbackDao.save(callback);
    }
}
