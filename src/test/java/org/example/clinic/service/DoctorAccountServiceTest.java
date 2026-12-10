package org.example.clinic.service;

import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.Specialization;
import org.example.clinic.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(DoctorAccountServiceTest.Config.class)
class DoctorAccountServiceTest {

    @Autowired
    private DoctorAccountService doctorAccountService;
    @Autowired
    private UserService userService;
    @Autowired
    private DoctorService doctorService;
    @Autowired
    private RecordingTransactionManager transactionManager;

    @Test
    void doctorProfileFailureRollsBackDoctorAccountCreation() {
        when(userService.register("Dr Smith", "doctor@example.com", "password123", "DOCTOR"))
                .thenReturn(User.builder().id(12).build());
        doThrow(new IllegalStateException("doctor profile insert failed"))
                .when(doctorService).save(any(Doctor.class));

        assertThatThrownBy(() -> doctorAccountService.createDoctorAccount(
                "Dr Smith", "doctor@example.com", "password123", Specialization.CARDIOLOGY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("doctor profile insert failed");

        verify(userService).register("Dr Smith", "doctor@example.com", "password123", "DOCTOR");
        assertThat(transactionManager.rollbackCount()).isEqualTo(1);
        assertThat(transactionManager.commitCount()).isZero();
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean
        UserService userService() {
            return mock(UserService.class);
        }

        @Bean
        DoctorService doctorService() {
            return mock(DoctorService.class);
        }

        @Bean
        DoctorAccountService doctorAccountService(UserService userService, DoctorService doctorService) {
            return new DoctorAccountService(userService, doctorService);
        }

        @Bean
        RecordingTransactionManager transactionManager() {
            return new RecordingTransactionManager();
        }
    }

    static class RecordingTransactionManager implements PlatformTransactionManager {
        private final AtomicInteger rollbackCount = new AtomicInteger();
        private final AtomicInteger commitCount = new AtomicInteger();

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            commitCount.incrementAndGet();
        }

        @Override
        public void rollback(TransactionStatus status) {
            rollbackCount.incrementAndGet();
        }

        int rollbackCount() {
            return rollbackCount.get();
        }

        int commitCount() {
            return commitCount.get();
        }
    }
}
