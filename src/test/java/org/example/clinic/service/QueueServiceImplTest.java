package org.example.clinic.service;

import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.Queue;
import org.example.clinic.entity.QueueStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueueServiceImplTest {
    private static final Integer APPOINTMENT_ID = 21;
    private static final Integer DOCTOR_ID = 8;
    private static final LocalDate QUEUE_DATE = LocalDate.of(2026, 12, 14);

    @Mock
    private QueueDao queueDao;
    @Mock
    private DoctorDao doctorDao;

    private QueueServiceImpl queueService;

    @BeforeEach
    void setUp() {
        queueService = new QueueServiceImpl(queueDao, doctorDao);
    }

    @Test
    void createQueueEntryLocksDoctorBeforeReadingNumberAndPersistsDoctorAndDate() {
        when(doctorDao.lockById(DOCTOR_ID)).thenReturn(Optional.of(DOCTOR_ID));
        when(queueDao.nextQueueNumber(DOCTOR_ID, QUEUE_DATE)).thenReturn(4);
        ArgumentCaptor<Queue> queueCaptor = ArgumentCaptor.forClass(Queue.class);

        Queue created = queueService.createQueueEntry(APPOINTMENT_ID, DOCTOR_ID, QUEUE_DATE);

        InOrder calls = inOrder(doctorDao, queueDao);
        calls.verify(doctorDao).lockById(DOCTOR_ID);
        calls.verify(queueDao).nextQueueNumber(DOCTOR_ID, QUEUE_DATE);
        calls.verify(queueDao).save(queueCaptor.capture());
        Queue saved = queueCaptor.getValue();
        assertThat(saved.getAppointmentId()).isEqualTo(APPOINTMENT_ID);
        assertThat(saved.getDoctorId()).isEqualTo(DOCTOR_ID);
        assertThat(saved.getQueueDate()).isEqualTo(QUEUE_DATE);
        assertThat(saved.getQueueNumber()).isEqualTo(4);
        assertThat(saved.getStatus()).isEqualTo(QueueStatus.WAITING);
        assertThat(created).isSameAs(saved);
    }

    @Test
    void unknownDoctorIsRejectedBeforeReadingOrSavingQueueNumber() {
        when(doctorDao.lockById(DOCTOR_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queueService.createQueueEntry(APPOINTMENT_ID, DOCTOR_ID, QUEUE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Doctor not found.");

        verify(queueDao, never()).nextQueueNumber(DOCTOR_ID, QUEUE_DATE);
        verify(queueDao, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void duplicatePerDoctorDateNumberKeyBecomesFriendlyConflict() {
        when(doctorDao.lockById(DOCTOR_ID)).thenReturn(Optional.of(DOCTOR_ID));
        when(queueDao.nextQueueNumber(DOCTOR_ID, QUEUE_DATE)).thenReturn(4);
        doThrow(new DuplicateKeyException("Duplicate entry for key 'queue.uq_queue_doctor_date_number'"))
                .when(queueDao).save(org.mockito.ArgumentMatchers.any(Queue.class));

        assertThatThrownBy(() -> queueService.createQueueEntry(APPOINTMENT_ID, DOCTOR_ID, QUEUE_DATE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Queue number conflict. Please retry.");
    }

    @Test
    void createQueueEntryJoinsTheCallerTransaction() throws NoSuchMethodException {
        assertThat(QueueServiceImpl.class
                .getMethod("createQueueEntry", Integer.class, Integer.class, LocalDate.class)
                .isAnnotationPresent(Transactional.class)).isTrue();
    }
}
