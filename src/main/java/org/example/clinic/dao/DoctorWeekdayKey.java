package org.example.clinic.dao;

import org.example.clinic.entity.DayOfWeek;

public record DoctorWeekdayKey(Integer doctorId, DayOfWeek dayOfWeek) {}
