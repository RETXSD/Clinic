package org.example.clinic.dao;

import org.example.clinic.entity.DayOfWeek;
import org.example.clinic.entity.DoctorSchedule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Time;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public class DoctorScheduleDaoImpl implements DoctorScheduleDao {

    private final JdbcTemplate jdbc;

    public DoctorScheduleDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<DoctorSchedule> rowMapper = (rs, rowNum) -> DoctorSchedule.builder()
            .id(rs.getInt("id"))
            .doctorId(rs.getInt("doctor_id"))
            .dayOfWeek(DayOfWeek.valueOf(rs.getString("day_of_week")))
            .startTime(rs.getTime("start_time").toLocalTime())
            .endTime(rs.getTime("end_time").toLocalTime())
            .build();

    @Override
    public void save(DoctorSchedule s) {
        String sql = "INSERT INTO doctor_schedules (doctor_id, day_of_week, start_time, end_time) VALUES (?,?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, s.getDoctorId());
            ps.setString(2, s.getDayOfWeek().name());
            ps.setObject(3, s.getStartTime());
            ps.setObject(4, s.getEndTime());
            return ps;
        }, kh);
        s.setId(kh.getKey().intValue());
    }

    @Override
    public void update(DoctorSchedule s) {
        jdbc.update("UPDATE doctor_schedules SET day_of_week=?, start_time=?, end_time=? WHERE id=?",
                s.getDayOfWeek().name(), s.getStartTime(), s.getEndTime(), s.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM doctor_schedules WHERE id=?", id);
    }

    @Override
    public Optional<DoctorSchedule> findById(Integer id) {
        return jdbc.query("SELECT * FROM doctor_schedules WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<DoctorSchedule> findAll() {
        return jdbc.query("SELECT * FROM doctor_schedules", rowMapper);
    }

    @Override
    public List<DoctorSchedule> findByDoctorId(Integer doctorId) {
        return jdbc.query("SELECT * FROM doctor_schedules WHERE doctor_id=? ORDER BY FIELD(day_of_week,'MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY')",
                rowMapper, doctorId);
    }

    @Override
    public List<DoctorSchedule> findByDoctorIdAndDay(Integer doctorId, DayOfWeek day) {
        return jdbc.query("SELECT * FROM doctor_schedules WHERE doctor_id=? AND day_of_week=?",
                rowMapper, doctorId, day.name());
    }

    @Override
    public Set<Integer> findDoctorIdsWithScheduleCoveringSlot(Collection<Integer> doctorIds, DayOfWeek day,
                                                              LocalTime slotStart, LocalTime slotEnd) {
        if (doctorIds == null || doctorIds.isEmpty()) return Set.of();

        String placeholders = String.join(",", Collections.nCopies(doctorIds.size(), "?"));
        String sql = "SELECT DISTINCT doctor_id FROM doctor_schedules WHERE doctor_id IN (" + placeholders + ") "
                + "AND day_of_week=? AND start_time<=? AND end_time>=?";
        List<Object> parameters = new ArrayList<>(doctorIds);
        parameters.add(day.name());
        parameters.add(Time.valueOf(slotStart));
        parameters.add(Time.valueOf(slotEnd));
        return new LinkedHashSet<>(jdbc.query(sql, (rs, rowNum) -> rs.getInt("doctor_id"), parameters.toArray()));
    }
}
