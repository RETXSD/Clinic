package org.example.clinic.dao;

import org.example.clinic.entity.DoctorTimeOff;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
public class DoctorTimeOffDaoImpl implements DoctorTimeOffDao {
    private final JdbcTemplate jdbc;

    public DoctorTimeOffDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final org.springframework.jdbc.core.RowMapper<DoctorTimeOff> rowMapper = (rs, rowNum) ->
            DoctorTimeOff.builder()
                    .id(rs.getInt("id"))
                    .doctorId(rs.getInt("doctor_id"))
                    .dateFrom(rs.getDate("date_from").toLocalDate())
                    .dateTo(rs.getDate("date_to").toLocalDate())
                    .reason(rs.getString("reason"))
                    .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
                    .build();

    @Override
    public void save(DoctorTimeOff timeOff) {
        String sql = "INSERT INTO doctor_time_off (doctor_id,date_from,date_to,reason,created_at) VALUES (?,?,?,?,?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            statement.setInt(1, timeOff.getDoctorId());
            statement.setDate(2, Date.valueOf(timeOff.getDateFrom()));
            statement.setDate(3, Date.valueOf(timeOff.getDateTo()));
            statement.setString(4, timeOff.getReason());
            statement.setTimestamp(5, Timestamp.valueOf(timeOff.getCreatedAt()));
            return statement;
        }, keyHolder);
        timeOff.setId(keyHolder.getKey().intValue());
    }

    @Override
    public Optional<DoctorTimeOff> findById(Integer id) {
        return jdbc.query("SELECT * FROM doctor_time_off WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<DoctorTimeOff> findByDoctorId(Integer doctorId) {
        return jdbc.query("SELECT * FROM doctor_time_off WHERE doctor_id=? ORDER BY date_from,id", rowMapper, doctorId);
    }

    @Override
    public boolean existsOverlap(Integer doctorId, java.time.LocalDate dateFrom, java.time.LocalDate dateTo) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM doctor_time_off WHERE doctor_id=? "
                        + "AND date_from<=? AND date_to>=?",
                Long.class, doctorId, Date.valueOf(dateTo), Date.valueOf(dateFrom));
        return count != null && count > 0;
    }

    @Override
    public boolean existsOnDate(Integer doctorId, java.time.LocalDate date) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM doctor_time_off WHERE doctor_id=? "
                        + "AND date_from<=? AND date_to>=?",
                Long.class, doctorId, Date.valueOf(date), Date.valueOf(date));
        return count != null && count > 0;
    }

    @Override
    public List<DoctorTimeOff> findOverlappingForDoctors(Collection<Integer> doctorIds,
                                                         java.time.LocalDate dateFrom,
                                                         java.time.LocalDate dateTo) {
        if (doctorIds == null || doctorIds.isEmpty()) return List.of();
        String placeholders = String.join(",", Collections.nCopies(doctorIds.size(), "?"));
        List<Object> parameters = new ArrayList<>(doctorIds);
        parameters.add(Date.valueOf(dateTo));
        parameters.add(Date.valueOf(dateFrom));
        String sql = "SELECT * FROM doctor_time_off WHERE doctor_id IN (" + placeholders + ") "
                + "AND date_from<=? AND date_to>=?";
        return jdbc.query(sql, rowMapper, parameters.toArray());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM doctor_time_off WHERE id=?", id);
    }
}
