package org.example.clinic.dao;

import org.example.clinic.entity.Queue;
import org.example.clinic.entity.QueueStatus;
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
import java.util.List;
import java.util.Optional;

@Repository
public class QueueDaoImpl implements QueueDao {

    private static final String QUEUE_WITH_NAMES = """
            SELECT q.*, u.name AS patient_name, d.name AS doctor_name
            FROM queue q
            JOIN appointments a ON a.id = q.appointment_id
            JOIN users u ON u.id = a.patient_id
            LEFT JOIN doctors d ON d.id = q.doctor_id
            """;

    private final JdbcTemplate jdbc;

    public QueueDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<Queue> rowMapper = (rs, rowNum) -> {
        Timestamp calledAt = rs.getTimestamp("called_at");
        return Queue.builder()
                .id(rs.getInt("id"))
                .appointmentId(rs.getInt("appointment_id"))
                .doctorId(rs.getInt("doctor_id"))
                .queueDate(rs.getDate("queue_date").toLocalDate())
                .queueNumber(rs.getInt("queue_number"))
                .calledAt(calledAt != null ? calledAt.toLocalDateTime() : null)
                .status(QueueStatus.valueOf(rs.getString("status")))
                .build();
    };

    private final RowMapper<Queue> queueListMapper = (rs, rowNum) -> {
        Queue entry = rowMapper.mapRow(rs, rowNum);
        entry.setPatientName(rs.getString("patient_name"));
        entry.setDoctorName(rs.getString("doctor_name"));
        return entry;
    };

    @Override
    public void save(Queue q) {
        String sql = "INSERT INTO queue (appointment_id, doctor_id, queue_date, queue_number, status) "
                + "VALUES (?,?,?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, q.getAppointmentId());
            ps.setInt(2, q.getDoctorId());
            ps.setDate(3, Date.valueOf(q.getQueueDate()));
            ps.setInt(4, q.getQueueNumber());
            ps.setString(5, q.getStatus().name());
            return ps;
        }, kh);
        q.setId(kh.getKey().intValue());
    }

    @Override
    public void update(Queue q) {
        jdbc.update("UPDATE queue SET status=?, called_at=? WHERE id=?",
                q.getStatus().name(),
                q.getCalledAt() != null ? Timestamp.valueOf(q.getCalledAt()) : null,
                q.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM queue WHERE id=?", id);
    }

    @Override
    public Optional<Queue> findById(Integer id) {
        return jdbc.query("SELECT * FROM queue WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<Queue> findAll() {
        return jdbc.query("SELECT * FROM queue ORDER BY queue_number", rowMapper);
    }

    @Override
    public Optional<Queue> findByAppointmentId(Integer appointmentId) {
        return jdbc.query("SELECT * FROM queue WHERE appointment_id=?", rowMapper, appointmentId).stream().findFirst();
    }

    @Override
    public List<Queue> findByDate(LocalDate date) {
        return jdbc.query(QUEUE_WITH_NAMES + """
                WHERE q.queue_date = ?
                ORDER BY d.name, q.doctor_id, q.queue_number
                """, queueListMapper, Date.valueOf(date));
    }

    @Override
    public List<Queue> findByDoctorAndDate(Integer doctorId, LocalDate date) {
        return jdbc.query(QUEUE_WITH_NAMES + """
                WHERE q.doctor_id = ? AND q.queue_date = ?
                ORDER BY q.queue_number
                """, queueListMapper, doctorId, Date.valueOf(date));
    }

    @Override
    public List<Queue> findByStatus(QueueStatus status) {
        return jdbc.query("SELECT * FROM queue WHERE status=? ORDER BY queue_number", rowMapper, status.name());
    }

    @Override
    public int nextQueueNumber(Integer doctorId, LocalDate date) {
        // The outer payment transaction may already have a REPEATABLE READ snapshot before it locks the doctor.
        // This locking read sees the latest committed queue rows after waiting for that doctor lock.
        String sql = """
            SELECT COALESCE(MAX(queue_number), 0) + 1
            FROM queue
            WHERE doctor_id=? AND queue_date=?
            FOR UPDATE
            """;
        Integer next = jdbc.queryForObject(sql, Integer.class, doctorId, Date.valueOf(date));
        return next != null ? next : 1;
    }

    @Override
    public void deleteByAppointmentId(Integer appointmentId) {
        jdbc.update("DELETE FROM queue WHERE appointment_id=?", appointmentId);
    }

    @Override
    public void updateStatus(Integer id, QueueStatus status) {
        if (status == QueueStatus.CALLED) {
            jdbc.update("UPDATE queue SET status=?, called_at=NOW() WHERE id=?", status.name(), id);
        } else {
            jdbc.update("UPDATE queue SET status=? WHERE id=?", status.name(), id);
        }
    }
}
