package org.example.clinic.dao;

import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.ClinicOffering;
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

@Repository
public class ClinicOfferingDaoImpl implements ClinicOfferingDao {
    private final JdbcTemplate jdbc;

    public ClinicOfferingDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<ClinicOffering> mapper = (rs, rowNum) -> {
        String specialization = rs.getString("specialization");
        return ClinicOffering.builder()
                .id(rs.getInt("id"))
                .code(rs.getString("code"))
                .name(rs.getString("name"))
                .type(AppointmentType.valueOf(rs.getString("type")))
                .specialization(specialization == null ? null : Specialization.valueOf(specialization))
                .description(rs.getString("description"))
                .price(rs.getBigDecimal("price"))
                .durationMinutes(rs.getInt("duration_minutes"))
                .active(rs.getBoolean("is_active"))
                .build();
    };

    @Override
    public ClinicOffering save(ClinicOffering offering) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO clinic_services (code, name, type, specialization, description, price, duration_minutes, is_active)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, offering.getCode().trim().toUpperCase());
            ps.setString(2, offering.getName().trim());
            ps.setString(3, offering.getType().name());
            if (offering.getSpecialization() == null) ps.setNull(4, Types.VARCHAR);
            else ps.setString(4, offering.getSpecialization().name());
            ps.setString(5, offering.getDescription());
            ps.setBigDecimal(6, offering.getPrice());
            ps.setInt(7, offering.getDurationMinutes());
            ps.setBoolean(8, offering.isActive());
            return ps;
        }, keyHolder);
        offering.setId(keyHolder.getKey().intValue());
        return offering;
    }

    @Override
    public void update(ClinicOffering offering) {
        jdbc.update("""
                UPDATE clinic_services SET code=?, name=?, type=?, specialization=?, description=?, price=?, duration_minutes=?
                WHERE id=?
                """, offering.getCode().trim().toUpperCase(), offering.getName().trim(), offering.getType().name(),
                offering.getSpecialization() == null ? null : offering.getSpecialization().name(),
                offering.getDescription(), offering.getPrice(), offering.getDurationMinutes(), offering.getId());
    }

    @Override
    public void setActive(Integer id, boolean active) {
        jdbc.update("UPDATE clinic_services SET is_active=? WHERE id=?", active, id);
    }

    @Override
    public Optional<ClinicOffering> findById(Integer id) {
        return jdbc.query("SELECT * FROM clinic_services WHERE id=?", mapper, id).stream().findFirst();
    }

    @Override
    public List<ClinicOffering> findAll() {
        return jdbc.query("SELECT * FROM clinic_services ORDER BY type, name", mapper);
    }

    @Override
    public List<ClinicOffering> findAllActive() {
        return jdbc.query("SELECT * FROM clinic_services WHERE is_active=TRUE ORDER BY type, name", mapper);
    }
}
