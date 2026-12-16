package org.example.clinic.dao;

import org.example.clinic.entity.AppointmentEvent;

import java.util.List;

public interface AppointmentEventDao {
    void save(AppointmentEvent event);
    List<AppointmentEvent> findByAppointmentId(Integer appointmentId);
}
