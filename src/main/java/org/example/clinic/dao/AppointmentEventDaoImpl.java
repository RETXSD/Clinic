package org.example.clinic.dao;

import org.example.clinic.entity.AppointmentEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;

@Repository
public class AppointmentEventDaoImpl implements AppointmentEventDao {
    private final JdbcTemplate jdbc;

    public AppointmentEventDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    public void save(AppointmentEvent event) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO appointment_events
                      (appointment_id, event_type, actor_role, actor_id, from_date, from_time,
                       to_date, to_time, note, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, event.getAppointmentId());
            ps.setString(2, event.getEventType());
            ps.setString(3, event.getActorRole());
            if (event.getActorId() == null) ps.setNull(4, Types.INTEGER); else ps.setInt(4, event.getActorId());
            setDate(ps, 5, event.getFromDate());
            setTime(ps, 6, event.getFromTime());
            setDate(ps, 7, event.getToDate());
            setTime(ps, 8, event.getToTime());
            ps.setString(9, event.getNote());
            ps.setTimestamp(10, Timestamp.valueOf(event.getCreatedAt()));
            return ps;
        }, keyHolder);
        event.setId(keyHolder.getKey().intValue());
    }

    @Override
    public List<AppointmentEvent> findByAppointmentId(Integer appointmentId) {
        return jdbc.query("SELECT * FROM appointment_events WHERE appointment_id=? ORDER BY id", (rs, rowNum) -> {
            Date fromDate = rs.getDate("from_date");
            Time fromTime = rs.getTime("from_time");
            Date toDate = rs.getDate("to_date");
            Time toTime = rs.getTime("to_time");
            return AppointmentEvent.builder()
                    .id(rs.getInt("id"))
                    .appointmentId(rs.getInt("appointment_id"))
                    .eventType(rs.getString("event_type"))
                    .actorRole(rs.getString("actor_role"))
                    .actorId(rs.getObject("actor_id") == null ? null : rs.getInt("actor_id"))
                    .fromDate(fromDate == null ? null : fromDate.toLocalDate())
                    .fromTime(fromTime == null ? null : fromTime.toLocalTime())
                    .toDate(toDate == null ? null : toDate.toLocalDate())
                    .toTime(toTime == null ? null : toTime.toLocalTime())
                    .note(rs.getString("note"))
                    .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
                    .build();
        }, appointmentId);
    }

    private static void setDate(PreparedStatement ps, int index, java.time.LocalDate value) throws java.sql.SQLException {
        if (value == null) ps.setNull(index, Types.DATE); else ps.setDate(index, Date.valueOf(value));
    }

    private static void setTime(PreparedStatement ps, int index, java.time.LocalTime value) throws java.sql.SQLException {
        if (value == null) ps.setNull(index, Types.TIME); else ps.setTime(index, Time.valueOf(value));
    }
}
