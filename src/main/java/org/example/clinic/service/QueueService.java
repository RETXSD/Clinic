package org.example.clinic.service;

import org.example.clinic.entity.Queue;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface QueueService {
    Queue createQueueEntry(Integer appointmentId, Integer doctorId, LocalDate date);
    Optional<Queue> findByAppointmentId(Integer appointmentId);
    List<Queue> findByDate(LocalDate date);
    List<Queue> findByDoctorAndDate(Integer doctorId, LocalDate date);
    void callNext(Integer queueId);
    void markDone(Integer queueId);
}
