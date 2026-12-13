package org.example.clinic.dao;

import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.Specialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class AppointmentDaoImpl implements AppointmentDao {

    private final JdbcTemplate jdbc;

    @Autowired
    public AppointmentDaoImpl(DataSource dataSource) {
        this(new JdbcTemplate(dataSource));
    }

    AppointmentDaoImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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
        Time endTime = rs.getTime("end_time");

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
                .endTime(endTime != null ? endTime.toLocalTime() : null)
                .scheduleId(rs.getObject("schedule_id") != null ? rs.getInt("schedule_id") : null)
                .seatNo(rs.getObject("seat_no") != null ? rs.getInt("seat_no") : null)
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
               type, specialization, date, time, end_time, schedule_id, seat_no, status, notes)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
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
            if (a.getEndTime() != null) ps.setTime(11, Time.valueOf(a.getEndTime())); else ps.setNull(11, Types.TIME);
            if (a.getScheduleId() != null) ps.setInt(12, a.getScheduleId()); else ps.setNull(12, Types.INTEGER);
            if (a.getSeatNo() != null) ps.setInt(13, a.getSeatNo()); else ps.setNull(13, Types.INTEGER);
            ps.setString(14, a.getStatus().name());
            ps.setString(15, a.getNotes());
            return ps;
        }, kh);
        a.setId(kh.getKey().intValue());
    }

    @Override
    public void update(Appointment a) {
        jdbc.update("""
            UPDATE appointments SET doctor_id=?, receptionist_id=?, service_id=?, service_name_snapshot=?,
              service_price_snapshot=?, type=?, specialization=?, date=?, time=?, end_time=?, schedule_id=?, seat_no=?, status=?, notes=? WHERE id=?
            """,
                a.getDoctorId(), a.getReceptionistId(), a.getServiceId(), a.getServiceNameSnapshot(),
                a.getServicePriceSnapshot(), a.getType().name(),
                a.getSpecialization() != null ? a.getSpecialization().name() : null,
                Date.valueOf(a.getDate()), Time.valueOf(a.getTime()),
                a.getEndTime() != null ? Time.valueOf(a.getEndTime()) : null,
                a.getScheduleId(), a.getStatus() == AppointmentStatus.CANCELLED ? null : a.getSeatNo(),
                a.getStatus().name(), a.getNotes(), a.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM appointments WHERE id=?", id);
    }

    @Override
    public Optional<Appointment> findById(Integer id) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            WHERE a.id=?
            """;
        return jdbc.query(sql, rowMapper, id).stream().findFirst();
    }

    @Override
    public List<Appointment> findAll() {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            ORDER BY a.date DESC, a.time DESC
            """;
        return jdbc.query(sql, rowMapper);
    }

    @Override
    public List<Appointment> findByPatientId(Integer patientId) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            WHERE a.patient_id=?
            ORDER BY a.date DESC
            """;
        return jdbc.query(sql, rowMapper, patientId);
    }

    @Override
    public List<Appointment> findByDoctorId(Integer doctorId) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            WHERE a.doctor_id=?
            ORDER BY a.date DESC
            """;
        return jdbc.query(sql, rowMapper, doctorId);
    }

    @Override
    public List<Appointment> findByStatus(AppointmentStatus status) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            WHERE a.status=?
            ORDER BY a.date ASC
            """;
        return jdbc.query(sql, rowMapper, status.name());
    }

    @Override
    public List<Appointment> findByDateAndDoctorId(LocalDate date, Integer doctorId) {
        String sql = """
            SELECT a.*, u.name AS patient_name, d.name AS doctor_name
            FROM appointments a
            LEFT JOIN users u ON a.patient_id = u.id
            LEFT JOIN doctors d ON a.doctor_id = d.id
            WHERE a.date=? AND a.doctor_id=?
            ORDER BY a.time ASC
            """;
        return jdbc.query(sql, rowMapper, Date.valueOf(date), doctorId);
    }

    @Override
    public long countUpcomingByDoctorId(Integer doctorId, LocalDate fromDate) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM appointments "
                        + "WHERE doctor_id=? AND date>=? AND status NOT IN (?, ?)",
                Long.class, doctorId, Date.valueOf(fromDate),
                AppointmentStatus.CANCELLED.name(), AppointmentStatus.DONE.name());
        return count == null ? 0 : count;
    }

    @Override
    public Map<ScheduleDateKey, Long> countNonCancelledByScheduleAndDate(
            Collection<Integer> scheduleIds, LocalDate fromDate, LocalDate toDate) {
        if (scheduleIds == null || scheduleIds.isEmpty()) return Map.of();

        String placeholders = String.join(",", Collections.nCopies(scheduleIds.size(), "?"));
        String sql = "SELECT schedule_id, date AS appointment_date, COUNT(*) AS appointment_count "
                + "FROM appointments WHERE schedule_id IN (" + placeholders + ") "
                + "AND date BETWEEN ? AND ? AND status <> 'CANCELLED' GROUP BY schedule_id, date";
        List<Object> parameters = new ArrayList<>(scheduleIds);
        parameters.add(Date.valueOf(fromDate));
        parameters.add(Date.valueOf(toDate));
        return jdbc.query(sql, rs -> {
            Map<ScheduleDateKey, Long> counts = new LinkedHashMap<>();
            while (rs.next()) {
                counts.put(new ScheduleDateKey(rs.getInt("schedule_id"),
                        rs.getDate("appointment_date").toLocalDate()), rs.getLong("appointment_count"));
            }
            return counts;
        }, parameters.toArray());
    }

    @Override
    public boolean existsNonCancelledForPatientScheduleDate(Integer patientId, Integer scheduleId, LocalDate date) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM appointments "
                        + "WHERE patient_id=? AND schedule_id=? AND date=? AND status <> 'CANCELLED'",
                Long.class, patientId, scheduleId, Date.valueOf(date));
        return count != null && count > 0;
    }

    @Override
    public long countNonCancelledForScheduleDate(Integer scheduleId, LocalDate date) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM appointments "
                        + "WHERE schedule_id=? AND date=? AND status <> 'CANCELLED'",
                Long.class, scheduleId, Date.valueOf(date));
        return count == null ? 0 : count;
    }

    @Override
    public List<Integer> findUsedSeatNumbers(Integer scheduleId, LocalDate date) {
        return jdbc.query("SELECT seat_no FROM appointments "
                        + "WHERE schedule_id=? AND date=? AND status <> 'CANCELLED' AND seat_no IS NOT NULL",
                (rs, rowNum) -> rs.getInt("seat_no"), scheduleId, Date.valueOf(date));
    }

    @Override
    public long countAwaitingPaymentByPatient(Integer patientId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE patient_id=? AND status=?",
                Long.class, patientId, AppointmentStatus.APPROVED_AWAITING_PAYMENT.name());
        return count == null ? 0 : count;
    }

    @Override
    public void updateStatus(Integer id, AppointmentStatus status) {
        if (status == AppointmentStatus.CANCELLED) {
            jdbc.update("UPDATE appointments SET status=?, seat_no=NULL WHERE id=?", status.name(), id);
        } else {
            jdbc.update("UPDATE appointments SET status=? WHERE id=?", status.name(), id);
        }
    }
}
