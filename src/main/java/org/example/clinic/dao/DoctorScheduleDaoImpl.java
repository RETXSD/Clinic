package org.example.clinic.dao;

import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.DoctorSchedule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Repository
public class DoctorScheduleDaoImpl implements DoctorScheduleDao {

    private final JdbcTemplate jdbc;

    @Autowired
    public DoctorScheduleDaoImpl(DataSource dataSource) {
        this(new JdbcTemplate(dataSource));
    }

    DoctorScheduleDaoImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private final RowMapper<DoctorSchedule> rowMapper = (rs, rowNum) -> DoctorSchedule.builder()
            .id(rs.getInt("id"))
            .doctorId(rs.getInt("doctor_id"))
            .dayOfWeek(DayOfWeek.valueOf(rs.getString("day_of_week")))
            .startTime(rs.getTime("start_time").toLocalTime())
            .endTime(rs.getTime("end_time").toLocalTime())
            .quota(rs.getInt("quota"))
            .build();

    @Override
    public void save(DoctorSchedule s) {
        String sql = "INSERT INTO doctor_schedules (doctor_id, day_of_week, start_time, end_time, quota) VALUES (?,?,?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, s.getDoctorId());
            ps.setString(2, s.getDayOfWeek().name());
            ps.setObject(3, s.getStartTime());
            ps.setObject(4, s.getEndTime());
            ps.setObject(5, s.getQuota());
            return ps;
        }, kh);
        s.setId(kh.getKey().intValue());
    }

    @Override
    public void update(DoctorSchedule s) {
        jdbc.update("UPDATE doctor_schedules SET day_of_week=?, start_time=?, end_time=?, quota=? WHERE id=?",
                s.getDayOfWeek().name(), s.getStartTime(), s.getEndTime(), s.getQuota(), s.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM doctor_schedules WHERE id=?", id);
    }

    @Override
    public Optional<DoctorSchedule> findById(Integer id) {
        return jdbc.query("SELECT id, doctor_id, day_of_week, start_time, end_time, quota "
                + "FROM doctor_schedules WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<DoctorSchedule> findAll() {
        return jdbc.query("SELECT id, doctor_id, day_of_week, start_time, end_time, quota "
                + "FROM doctor_schedules", rowMapper);
    }

    @Override
    public List<DoctorSchedule> findByDoctorId(Integer doctorId) {
        return jdbc.query("SELECT id, doctor_id, day_of_week, start_time, end_time, quota "
                        + "FROM doctor_schedules WHERE doctor_id=? ORDER BY FIELD(day_of_week,'MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY')",
                rowMapper, doctorId);
    }

    @Override
    public List<DoctorSchedule> findByDoctorIdAndDay(Integer doctorId, DayOfWeek day) {
        return jdbc.query("SELECT id, doctor_id, day_of_week, start_time, end_time, quota "
                        + "FROM doctor_schedules WHERE doctor_id=? AND day_of_week=?",
                rowMapper, doctorId, day.name());
    }

    @Override
    public List<DoctorSchedule> findByDoctorIds(Collection<Integer> doctorIds) {
        if (doctorIds == null || doctorIds.isEmpty()) return List.of();
        String placeholders = String.join(",", Collections.nCopies(doctorIds.size(), "?"));
        String sql = "SELECT id, doctor_id, day_of_week, start_time, end_time, quota "
                + "FROM doctor_schedules WHERE doctor_id IN (" + placeholders + ") "
                + "ORDER BY FIELD(day_of_week,'MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY'), start_time";
        return jdbc.query(sql, rowMapper, doctorIds.toArray());
    }

    @Override
    public Map<DoctorWeekdayKey, LocalTime> findLatestEndByDoctorIds(Collection<Integer> doctorIds) {
        if (doctorIds == null || doctorIds.isEmpty()) return Map.of();
        String placeholders = String.join(",", Collections.nCopies(doctorIds.size(), "?"));
        String sql = "SELECT doctor_id,day_of_week,MAX(end_time) AS latest_end "
                + "FROM doctor_schedules WHERE doctor_id IN (" + placeholders + ") "
                + "GROUP BY doctor_id,day_of_week";
        return jdbc.query(sql, rs -> {
            Map<DoctorWeekdayKey, LocalTime> result = new LinkedHashMap<>();
            while (rs.next()) {
                result.put(new DoctorWeekdayKey(rs.getInt("doctor_id"),
                        DayOfWeek.valueOf(rs.getString("day_of_week"))),
                        rs.getTime("latest_end").toLocalTime());
            }
            return result;
        }, doctorIds.toArray());
    }

    @Override
    public Optional<DoctorSchedule> lockById(Integer scheduleId) {
        return jdbc.query("SELECT id, doctor_id, day_of_week, start_time, end_time, quota "
                + "FROM doctor_schedules WHERE id=? FOR UPDATE", rowMapper, scheduleId).stream().findFirst();
    }

    @Override
    public List<Integer> lockIdsByDoctorId(Integer doctorId) {
        return jdbc.query("SELECT id FROM doctor_schedules WHERE doctor_id=? ORDER BY id FOR UPDATE",
                (rs, rowNum) -> rs.getInt("id"), doctorId);
    }

    @Override
    public void updateQuota(Integer scheduleId, Integer quota) {
        jdbc.update("UPDATE doctor_schedules SET quota=? WHERE id=?", quota, scheduleId);
    }

    @Override
    public long countUpcomingAppointments(Integer scheduleId, LocalDate fromDate) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM appointments "
                + "WHERE schedule_id=? AND date>=? AND status NOT IN ('CANCELLED','DONE')",
                Long.class, scheduleId, Date.valueOf(fromDate));
        return count == null ? 0 : count;
    }

    @Override
    public boolean hasOpenRescheduleOffers(Integer scheduleId, LocalDateTime now) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM reschedule_offers
                               WHERE schedule_id=? AND status='OFFERED' AND expires_at>?)
                """, Boolean.class, scheduleId, Timestamp.valueOf(now)));
    }

}
