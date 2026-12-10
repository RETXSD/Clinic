package org.example.clinic.dao;

import org.example.clinic.entity.Prescription;
import org.example.clinic.entity.PrescriptionStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class PrescriptionDaoImpl implements PrescriptionDao {

    private final JdbcTemplate jdbc;

    public PrescriptionDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<Prescription> rowMapper = (rs, rowNum) -> {
        Timestamp processedAt = rs.getTimestamp("processed_at");
        return Prescription.builder()
                .id(rs.getInt("id"))
                .medicalRecordId(rs.getInt("medical_record_id"))
                .status(PrescriptionStatus.valueOf(rs.getString("status")))
                .processedBy(rs.getObject("processed_by") != null ? rs.getInt("processed_by") : null)
                .processedAt(processedAt != null ? processedAt.toLocalDateTime() : null)
                .build();
    };

    @Override
    public void save(Prescription p) {
        String sql = "INSERT INTO prescriptions (medical_record_id, status) VALUES (?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, p.getMedicalRecordId());
            ps.setString(2, p.getStatus().name());
            return ps;
        }, kh);
        p.setId(kh.getKey().intValue());
    }

    @Override
    public void update(Prescription p) {
        jdbc.update("UPDATE prescriptions SET status=?, processed_by=?, processed_at=? WHERE id=?",
                p.getStatus().name(), p.getProcessedBy(),
                p.getProcessedAt() != null ? Timestamp.valueOf(p.getProcessedAt()) : null,
                p.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM prescriptions WHERE id=?", id);
    }

    @Override
    public Optional<Prescription> findById(Integer id) {
        return jdbc.query("SELECT * FROM prescriptions WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<Prescription> findAll() {
        return jdbc.query("SELECT * FROM prescriptions", rowMapper);
    }

    @Override
    public Optional<Prescription> findByMedicalRecordId(Integer medicalRecordId) {
        return jdbc.query("SELECT * FROM prescriptions WHERE medical_record_id=?", rowMapper, medicalRecordId).stream().findFirst();
    }

    @Override
    public List<Prescription> findByStatus(PrescriptionStatus status) {
        return jdbc.query("SELECT * FROM prescriptions WHERE status=?", rowMapper, status.name());
    }

    @Override
    public void updateStatus(Integer id, PrescriptionStatus status, Integer processedBy) {
        jdbc.update("UPDATE prescriptions SET status=?, processed_by=?, processed_at=? WHERE id=?",
                status.name(), processedBy, Timestamp.valueOf(LocalDateTime.now()), id);
    }
}
