package org.example.clinic.dao;

import org.example.clinic.entity.MedicalRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

@Repository
public class MedicalRecordDaoImpl implements MedicalRecordDao {

    private final JdbcTemplate jdbc;

    public MedicalRecordDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<MedicalRecord> rowMapper = (rs, rowNum) -> MedicalRecord.builder()
            .id(rs.getInt("id"))
            .appointmentId(rs.getInt("appointment_id"))
            .doctorId(rs.getInt("doctor_id"))
            .complaint(rs.getString("complaint"))
            .diagnosis(rs.getString("diagnosis"))
            .notes(rs.getString("notes"))
            .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
            .build();

    @Override
    public void save(MedicalRecord mr) {
        String sql = "INSERT INTO medical_records (appointment_id, doctor_id, complaint, diagnosis, notes) VALUES (?,?,?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, mr.getAppointmentId());
            ps.setInt(2, mr.getDoctorId());
            ps.setString(3, mr.getComplaint());
            ps.setString(4, mr.getDiagnosis());
            ps.setString(5, mr.getNotes());
            return ps;
        }, kh);
        mr.setId(kh.getKey().intValue());
    }

    @Override
    public void update(MedicalRecord mr) {
        jdbc.update("UPDATE medical_records SET complaint=?, diagnosis=?, notes=? WHERE id=?",
                mr.getComplaint(), mr.getDiagnosis(), mr.getNotes(), mr.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM medical_records WHERE id=?", id);
    }

    @Override
    public Optional<MedicalRecord> findById(Integer id) {
        return jdbc.query("SELECT * FROM medical_records WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<MedicalRecord> findAll() {
        return jdbc.query("SELECT * FROM medical_records ORDER BY created_at DESC", rowMapper);
    }

    @Override
    public Optional<MedicalRecord> findByAppointmentId(Integer appointmentId) {
        return jdbc.query("SELECT * FROM medical_records WHERE appointment_id=?", rowMapper, appointmentId).stream().findFirst();
    }

    @Override
    public List<MedicalRecord> findByDoctorId(Integer doctorId) {
        return jdbc.query("SELECT * FROM medical_records WHERE doctor_id=? ORDER BY created_at DESC", rowMapper, doctorId);
    }

    @Override
    public List<MedicalRecord> findByPatientUserId(Integer patientUserId) {
        String sql = """
            SELECT mr.* FROM medical_records mr
            JOIN appointments a ON a.id = mr.appointment_id
            WHERE a.patient_id = ?
            ORDER BY mr.created_at DESC
            """;
        return jdbc.query(sql, rowMapper, patientUserId);
    }
}
