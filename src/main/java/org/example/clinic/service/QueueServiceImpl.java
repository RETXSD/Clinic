package org.example.clinic.service;

import org.example.clinic.dao.QueueDao;
import org.example.clinic.entity.Queue;
import org.example.clinic.entity.QueueStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
public class QueueServiceImpl implements QueueService {

    private final QueueDao queueDao;

    public QueueServiceImpl(QueueDao queueDao) {
        this.queueDao = queueDao;
    }

    @Override
    public Queue createQueueEntry(Integer appointmentId, Integer doctorId, LocalDate date) {
        int number = queueDao.nextQueueNumber(doctorId, date);
        Queue queue = Queue.builder()
                .appointmentId(appointmentId)
                .queueNumber(number)
                .status(QueueStatus.WAITING)
                .build();
        queueDao.save(queue);
        return queue;
    }

    @Override
    public Optional<Queue> findByAppointmentId(Integer appointmentId) {
        return queueDao.findByAppointmentId(appointmentId);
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
