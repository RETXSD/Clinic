package org.example.clinic.dao;

import org.example.clinic.entity.AppointmentSlot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public class AppointmentSlotDaoImpl implements AppointmentSlotDao {
    private final JdbcTemplate jdbc;

    public AppointmentSlotDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<AppointmentSlot> mapper = (rs, rowNum) -> AppointmentSlot.builder()
            .id(rs.getInt("id"))
            .slotDate(rs.getDate("slot_date").toLocalDate())
            .startTime(rs.getTime("start_time").toLocalTime())
            .endTime(rs.getTime("end_time").toLocalTime())
            .quota(rs.getInt("quota"))
            .bookedCount(rs.getInt("booked_count"))
            .active(rs.getBoolean("is_active"))
            .build();

    private static final String SELECT_WITH_BOOKING_COUNT = """
            SELECT s.*,
                   (SELECT COUNT(*) FROM appointments a
                    WHERE a.slot_id=s.id AND a.status <> 'CANCELLED') AS booked_count
            FROM appointment_slots s
            """;

    @Override
    public AppointmentSlot save(AppointmentSlot slot) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO appointment_slots (slot_date, start_time, end_time, quota, is_active)
                    VALUES (?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setDate(1, java.sql.Date.valueOf(slot.getSlotDate()));
            statement.setTime(2, java.sql.Time.valueOf(slot.getStartTime()));
            statement.setTime(3, java.sql.Time.valueOf(slot.getEndTime()));
            statement.setInt(4, slot.getQuota());
            statement.setBoolean(5, slot.isActive());
            return statement;
        }, keyHolder);
        slot.setId(keyHolder.getKey().intValue());
        slot.setBookedCount(0);
        return slot;
    }

    @Override
    public List<AppointmentSlot> findAll() {
        return jdbc.query(SELECT_WITH_BOOKING_COUNT + " ORDER BY s.slot_date DESC, s.start_time ASC", mapper);
    }

    @Override
    public List<AppointmentSlot> findByDate(LocalDate date) {
        return jdbc.query(SELECT_WITH_BOOKING_COUNT + " WHERE s.slot_date=? ORDER BY s.start_time ASC",
                mapper, java.sql.Date.valueOf(date));
    }

    @Override
    public List<AppointmentSlot> findActiveByDate(LocalDate date) {
        return jdbc.query(SELECT_WITH_BOOKING_COUNT + " WHERE s.slot_date=? AND s.is_active=TRUE ORDER BY s.start_time ASC",
                mapper, java.sql.Date.valueOf(date));
    }

    @Override
    public Optional<AppointmentSlot> lockById(Integer id) {
        return jdbc.query(SELECT_WITH_BOOKING_COUNT + " WHERE s.id=? FOR UPDATE", mapper, id).stream().findFirst();
    }

    @Override
    public int countNonCancelledAppointments(Integer slotId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE slot_id=? AND status <> 'CANCELLED'",
                Integer.class, slotId);
        return count == null ? 0 : count;
    }

    @Override
    public void updateQuota(Integer id, Integer quota) {
        jdbc.update("UPDATE appointment_slots SET quota=? WHERE id=?", quota, id);
    }

    @Override
    public void setActive(Integer id, boolean active) {
        jdbc.update("UPDATE appointment_slots SET is_active=? WHERE id=?", active, id);
    }
}
