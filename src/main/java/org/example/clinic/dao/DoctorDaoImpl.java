package org.example.clinic.dao;

import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.Specialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.util.List;
import java.util.Optional;

/**
 * DoctorDaoImpl — JDBC implementation (DAO Pattern).
 */
@Repository
public class DoctorDaoImpl implements DoctorDao {

    private final JdbcTemplate jdbc;

    public DoctorDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<Doctor> rowMapper = (rs, rowNum) -> Doctor.builder()
            .id(rs.getInt("id"))
            .userId(rs.getObject("user_id") != null ? rs.getInt("user_id") : null)
            .name(rs.getString("name"))
            .specialization(Specialization.valueOf(rs.getString("specialization")))
            .active(rs.getBoolean("is_active"))
            .build();

    @Override
    public void save(Doctor doctor) {
        String sql = "INSERT INTO doctors (user_id, name, specialization, is_active) VALUES (?, ?, ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            if (doctor.getUserId() != null) ps.setInt(1, doctor.getUserId());
            else ps.setNull(1, Types.INTEGER);
            ps.setString(2, doctor.getName());
            ps.setString(3, doctor.getSpecialization().name());
            ps.setBoolean(4, doctor.isActive());
            return ps;
        }, keyHolder);
        doctor.setId(keyHolder.getKey().intValue());
    }

    @Override
    public void update(Doctor doctor) {
        jdbc.update("UPDATE doctors SET user_id=?, name=?, specialization=?, is_active=? WHERE id=?",
                doctor.getUserId(), doctor.getName(), doctor.getSpecialization().name(),
                doctor.isActive(), doctor.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM doctors WHERE id=?", id);
    }

    @Override
    public Optional<Doctor> findById(Integer id) {
        List<Doctor> result = jdbc.query("SELECT * FROM doctors WHERE id=?", rowMapper, id);
        return result.stream().findFirst();
    }

    @Override
    public List<Doctor> findAll() {
        return jdbc.query("SELECT * FROM doctors ORDER BY name", rowMapper);
    }

    @Override
    public List<Doctor> findBySpecialization(Specialization specialization) {
        return jdbc.query("SELECT * FROM doctors WHERE specialization=? AND is_active=TRUE ORDER BY name",
                rowMapper, specialization.name());
    }

    @Override
    public List<Doctor> findAllActive() {
        return jdbc.query("SELECT * FROM doctors WHERE is_active=TRUE ORDER BY name", rowMapper);
    }

    @Override
    public Optional<Doctor> findByUserId(Integer userId) {
        List<Doctor> result = jdbc.query("SELECT * FROM doctors WHERE user_id=?", rowMapper, userId);
        return result.stream().findFirst();
    }

    @Override
    public Optional<Integer> lockById(Integer id) {
        List<Integer> result = jdbc.query("SELECT id FROM doctors WHERE id=? FOR UPDATE",
                (rs, rowNum) -> rs.getInt("id"), id);
        return result.stream().findFirst();
    }
}
