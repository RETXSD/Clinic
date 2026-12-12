package org.example.clinic.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public record BookableSlot(Integer scheduleId, Integer doctorId, String doctorName,
                           LocalDate date, LocalTime startTime, LocalTime endTime,
                           Integer quota, long remaining, boolean full) {
    private static final DateTimeFormatter DISPLAY_DATE =
            DateTimeFormatter.ofPattern("EEE, dd MMM uuuu", Locale.ENGLISH);

    public String displayDate() {
        return date.format(DISPLAY_DATE);
    }

    public String displayTime() {
        return startTime + "–" + endTime;
    }

    public String selectionValue() {
        return scheduleId + "|" + date;
    }
}
