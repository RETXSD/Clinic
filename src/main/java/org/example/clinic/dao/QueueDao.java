package org.example.clinic.dao;

import org.example.clinic.entity.Queue;
import org.example.clinic.entity.QueueStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * QueueDao — DAO Pattern interface.
 */
public interface QueueDao extends GenericDao<Queue, Integer> {
    Optional<Queue> findByAppointmentId(Integer appointmentId);
    List<Queue> findByDate(LocalDate date);
    List<Queue> findByDoctorAndDate(Integer doctorId, LocalDate date);
    List<Queue> findByStatus(QueueStatus status);
    int nextQueueNumber(Integer doctorId, LocalDate date);
    void deleteByAppointmentId(Integer appointmentId);
    void updateStatus(Integer id, QueueStatus status);
}
