package org.example.clinic.dao;

import org.example.clinic.entity.PaymentCallback;

import java.util.List;

public interface PaymentCallbackDao {
    void save(PaymentCallback callback);
    List<PaymentCallback> findLatest(int limit);
}
