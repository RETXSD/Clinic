package org.example.clinic.service;

import org.example.clinic.dao.DoctorDao;
import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.Queue;
import org.example.clinic.entity.QueueStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
public class QueueServiceImpl implements QueueService {
    private static final String QUEUE_NUMBER_CONSTRAINT = "uq_queue_doctor_date_number";

    private final QueueDao queueDao;
    private final DoctorDao doctorDao;

    public QueueServiceImpl(QueueDao queueDao, DoctorDao doctorDao) {
        this.queueDao = queueDao;
        this.doctorDao = doctorDao;
    }

    @Override
    @Transactional
    public Queue createQueueEntry(Integer appointmentId, Integer doctorId, LocalDate date) {
        // Doctor row lock serializes assignments; this transaction holds it through insert/commit,
        // while the unique key remains the database-level guard against conflicting numbers.
        doctorDao.lockById(doctorId)
                .orElseThrow(() -> new IllegalArgumentException("Doctor not found."));
        int number = queueDao.nextQueueNumber(doctorId, date);
        Queue queue = Queue.builder()
                .appointmentId(appointmentId)
                .doctorId(doctorId)
                .queueDate(date)
                .queueNumber(number)
                .status(QueueStatus.WAITING)
                .build();
        try {
            queueDao.save(queue);
        } catch (DuplicateKeyException exception) {
            if (hasConstraint(exception, QUEUE_NUMBER_CONSTRAINT)) {
                throw new IllegalStateException("Queue number conflict. Please retry.", exception);
            }
            throw exception;
        }
        return queue;
    }

    private boolean hasConstraint(Throwable exception, String constraint) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current.getMessage() != null && current.getMessage().contains(constraint)) return true;
        }
        return false;
    }

    @Override
    public Optional<Queue> findByAppointmentId(Integer appointmentId) {
        return queueDao.findByAppointmentId(appointmentId);
    }

    @Override
    public List<Queue> findByDate(LocalDate date) {
        return queueDao.findByDate(date);
    }

    @Override
    public List<Queue> findByDoctorAndDate(Integer doctorId, LocalDate date) {
        return queueDao.findByDoctorAndDate(doctorId, date);
    }

    @Override
    public void callNext(Integer queueId) {
        queueDao.updateStatus(queueId, QueueStatus.CALLED);
    }

    @Override
    public void markDone(Integer queueId) {
        queueDao.updateStatus(queueId, QueueStatus.DONE);
    }
}
