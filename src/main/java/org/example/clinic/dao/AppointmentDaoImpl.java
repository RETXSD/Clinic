package org.example.clinic.dao;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.Specialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class AppointmentDaoImpl implements AppointmentDao {

    private final JdbcTemplate jdbc;

    public AppointmentDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<Appointment> rowMapper = (rs, rowNum) -> {
        String spec = rs.getString("specialization");
        String patientName = null;
        try {
            patientName = rs.getString("patient_name");
        } catch (java.sql.SQLException ignored) {}
        
        String doctorName = null;
        try {
            doctorName = rs.getString("doctor_name");
        } catch (java.sql.SQLException ignored) {}
        Time slotStartTime = rs.getTime("slot_start_time");
        Time slotEndTime = rs.getTime("slot_end_time");

        return Appointment.builder()
                .id(rs.getInt("id"))
                .patientId(rs.getInt("patient_id"))
                .doctorId(rs.getObject("doctor_id") != null ? rs.getInt("doctor_id") : null)
                .receptionistId(rs.getObject("receptionist_id") != null ? rs.getInt("receptionist_id") : null)
                .serviceId(rs.getObject("service_id") != null ? rs.getInt("service_id") : null)
                .serviceNameSnapshot(rs.getString("service_name_snapshot"))
                .servicePriceSnapshot(rs.getBigDecimal("service_price_snapshot"))
                .type(AppointmentType.valueOf(rs.getString("type")))
                .specialization(spec != null ? Specialization.valueOf(spec) : null)
                .date(rs.getDate("date").toLocalDate())
                .time(rs.getTime("time").toLocalTime())
                .slotId(rs.getObject("slot_id") != null ? rs.getInt("slot_id") : null)
                .slotStartTime(slotStartTime != null ? slotStartTime.toLocalTime() : null)
                .slotEndTime(slotEndTime != null ? slotEndTime.toLocalTime() : null)
                .status(AppointmentStatus.valueOf(rs.getString("status")))
                .notes(rs.getString("notes"))
                .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
                .updatedAt(rs.getTimestamp("updated_at").toLocalDateTime())
                .patientName(patientName)
                .doctorName(doctorName)
                .build();
    };

    @Override
    public void save(Appointment a) {
        String sql = """
            INSERT INTO appointments
              (patient_id, doctor_id, receptionist_id, service_id, service_name_snapshot, service_price_snapshot,
               type, specialization, date, time, slot_id, status, notes)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
            """;
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, a.getPatientId());
            if (a.getDoctorId() != null) ps.setInt(2, a.getDoctorId()); else ps.setNull(2, Types.INTEGER);
            if (a.getReceptionistId() != null) ps.setInt(3, a.getReceptionistId()); else ps.setNull(3, Types.INTEGER);
            if (a.getServiceId() != null) ps.setInt(4, a.getServiceId()); else ps.setNull(4, Types.INTEGER);
            ps.setString(5, a.getServiceNameSnapshot());
            ps.setBigDecimal(6, a.getServicePriceSnapshot());
            ps.setString(7, a.getType().name());
            if (a.getSpecialization() != null) ps.setString(8, a.getSpecialization().name()); else ps.setNull(8, Types.VARCHAR);
            ps.setDate(9, Date.valueOf(a.getDate()));
            ps.setTime(10, Time.valueOf(a.getTime()));
            if (a.getSlotId() != null) ps.setInt(11, a.getSlotId()); else ps.setNull(11, Types.INTEGER);
            ps.setString(12, a.getStatus().name());
            ps.setString(13, a.getNotes());
            return ps;
        }, kh);
        a.setId(kh.getKey().intValue());
    }

    @Override
    public void update(Appointment a) {
        jdbc.update("""
            UPDATE appointments SET doctor_id=?, receptionist_id=?, service_id=?, service_name_snapshot=?,
              service_price_snapshot=?, type=?, specialization=?, date=?, time=?, slot_id=?, status=?, notes=? WHERE id=?
            """,
                a.getDoctorId(), a.getReceptionistId(), a.getServiceId(), a.getServiceNameSnapshot(),
                a.getServicePriceSnapshot(), a.getType().name(),
                a.getSpecialization() != null ? a.getSpecialization().name() : null,
                Date.valueOf(a.getDate()), Time.valueOf(a.getTime()),
                a.getSlotId(), a.getStatus().name(), a.getNotes(), a.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM appointments WHERE id=?", id);
    }

    @Override
    public Optional<Appointment> findById(Integer id) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name,
                   s.start_time AS slot_start_time, s.end_time AS slot_end_time
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            LEFT JOIN appointment_slots s ON a.slot_id = s.id
            WHERE a.id=?
            """;
        return jdbc.query(sql, rowMapper, id).stream().findFirst();
    }

    @Override
    public List<Appointment> findAll() {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name,
                   s.start_time AS slot_start_time, s.end_time AS slot_end_time
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            LEFT JOIN appointment_slots s ON a.slot_id = s.id
            ORDER BY a.date DESC, a.time DESC
            """;
        return jdbc.query(sql, rowMapper);
    }

    @Override
    public List<Appointment> findByPatientId(Integer patientId) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name,
                   s.start_time AS slot_start_time, s.end_time AS slot_end_time
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            LEFT JOIN appointment_slots s ON a.slot_id = s.id
            WHERE a.patient_id=?
            ORDER BY a.date DESC
            """;
        return jdbc.query(sql, rowMapper, patientId);
    }

    @Override
    public List<Appointment> findByDoctorId(Integer doctorId) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name,
                   s.start_time AS slot_start_time, s.end_time AS slot_end_time
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            LEFT JOIN appointment_slots s ON a.slot_id = s.id
            WHERE a.doctor_id=?
            ORDER BY a.date DESC
            """;
        return jdbc.query(sql, rowMapper, doctorId);
    }

    @Override
    public List<Appointment> findByStatus(AppointmentStatus status) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name,
                   s.start_time AS slot_start_time, s.end_time AS slot_end_time
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            LEFT JOIN appointment_slots s ON a.slot_id = s.id
            WHERE a.status=?
            ORDER BY a.date ASC
            """;
        return jdbc.query(sql, rowMapper, status.name());
    }

    @Override
    public List<Appointment> findByDateAndDoctorId(LocalDate date, Integer doctorId) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name,
                   s.start_time AS slot_start_time, s.end_time AS slot_end_time
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            LEFT JOIN appointment_slots s ON a.slot_id = s.id
            WHERE a.date=? AND a.doctor_id=?
            ORDER BY a.time ASC
            """;
        return jdbc.query(sql, rowMapper, Date.valueOf(date), doctorId);
    }

    @Override
    public Map<Integer, Long> countActiveByDoctorForDate(LocalDate date, Collection<Integer> doctorIds) {
        if (doctorIds == null || doctorIds.isEmpty()) return Map.of();

        String placeholders = String.join(",", Collections.nCopies(doctorIds.size(), "?"));
        String sql = "SELECT doctor_id, COUNT(*) AS appointment_count FROM appointments "
                + "WHERE doctor_id IN (" + placeholders + ") AND date=? AND status <> 'CANCELLED' "
                + "GROUP BY doctor_id";
        List<Object> parameters = new ArrayList<>(doctorIds);
        parameters.add(Date.valueOf(date));
        return jdbc.query(sql, (ResultSetExtractor<Map<Integer, Long>>) rs -> {
            Map<Integer, Long> counts = new HashMap<>();
            while (rs.next()) counts.put(rs.getInt("doctor_id"), rs.getLong("appointment_count"));
            return counts;
        }, parameters.toArray());
    }

    @Override
    public void updateStatus(Integer id, AppointmentStatus status) {
        jdbc.update("UPDATE appointments SET status=? WHERE id=?", status.name(), id);
    }
}
