package org.example.clinic.service;

import org.example.clinic.dao.AppointmentSlotDao;
import org.example.clinic.entity.AppointmentSlot;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Service
public class AppointmentSlotService {
    private static final LocalTime CLINIC_START = LocalTime.of(7, 0);
    private static final LocalTime CLINIC_END = LocalTime.of(17, 0);

    private final AppointmentSlotDao slotDao;

    public AppointmentSlotService(AppointmentSlotDao slotDao) {
        this.slotDao = slotDao;
    }

    public List<AppointmentSlot> findAll() {
        return slotDao.findAll();
    }

    public List<AppointmentSlot> findBookableByDate(LocalDate date) {
        if (date == null || date.isBefore(LocalDate.now())) return List.of();
        LocalTime now = LocalTime.now();
        return slotDao.findActiveByDate(date).stream()
                .filter(slot -> slot.getRemainingCount() > 0)
                .filter(slot -> !date.equals(LocalDate.now()) || slot.getStartTime().isAfter(now))
                .toList();
    }

    public AppointmentSlot create(LocalDate date, LocalTime start, LocalTime end, int quota) {
        validateSlot(date, start, end, quota);
        boolean overlaps = slotDao.findByDate(date).stream()
                .anyMatch(existing -> start.isBefore(existing.getEndTime())
                        && end.isAfter(existing.getStartTime()));
        if (overlaps) {
            throw new IllegalArgumentException("This time period overlaps an existing slot for the selected date.");
        }
        return slotDao.save(AppointmentSlot.builder()
                .slotDate(date)
                .startTime(start)
                .endTime(end)
                .quota(quota)
                .bookedCount(0)
                .active(true)
                .build());
    }

    @Transactional
    public void updateQuota(Integer id, int quota) {
        if (quota < 1) throw new IllegalArgumentException("Quota must be at least one.");
        AppointmentSlot slot = slotDao.lockById(id)
                .orElseThrow(() -> new IllegalArgumentException("Appointment slot not found."));
        int booked = slotDao.countNonCancelledAppointments(id);
        if (quota < booked) {
            throw new IllegalArgumentException("Quota cannot be lower than the " + booked + " existing appointment(s).");
        }
        slotDao.updateQuota(slot.getId(), quota);
    }

    @Transactional
    public void setActive(Integer id, boolean active) {
        slotDao.lockById(id).orElseThrow(() -> new IllegalArgumentException("Appointment slot not found."));
        slotDao.setActive(id, active);
    }

    private void validateSlot(LocalDate date, LocalTime start, LocalTime end, int quota) {
        if (date == null || date.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Slot date must be today or a future date.");
        }
        if (start == null || end == null || start.isBefore(CLINIC_START)
                || end.isAfter(CLINIC_END) || !end.isAfter(start)) {
            throw new IllegalArgumentException("Slot must be within clinic hours 07:00–17:00 and end after it starts.");
        }
        if (date.equals(LocalDate.now()) && !start.isAfter(LocalTime.now())) {
            throw new IllegalArgumentException("A slot created for today must start in the future.");
        }
        if (quota < 1) throw new IllegalArgumentException("Quota must be at least one.");
    }
}
