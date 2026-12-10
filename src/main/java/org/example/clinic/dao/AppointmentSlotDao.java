package org.example.clinic.dao;

import org.example.clinic.entity.AppointmentSlot;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AppointmentSlotDao {
    AppointmentSlot save(AppointmentSlot slot);
    List<AppointmentSlot> findAll();
    List<AppointmentSlot> findByDate(LocalDate date);
    List<AppointmentSlot> findActiveByDate(LocalDate date);
    Optional<AppointmentSlot> lockById(Integer id);
    int countNonCancelledAppointments(Integer slotId);
    void updateQuota(Integer id, Integer quota);
    void setActive(Integer id, boolean active);
}
