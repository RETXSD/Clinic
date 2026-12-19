package org.example.clinic.service;

import org.example.clinic.dao.PaymentCallbackDao;
import org.example.clinic.entity.PaymentCallback;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class PaymentCallbackQueryService {
    private final PaymentCallbackDao callbackDao;

    public PaymentCallbackQueryService(PaymentCallbackDao callbackDao) {
        this.callbackDao = callbackDao;
    }

    public List<PaymentCallback> findLatest() {
        return callbackDao.findLatest(100);
    }
}
