package org.example.clinic.dao;

import org.example.clinic.entity.RescheduleOffer;
import org.example.clinic.entity.RescheduleOfferStatus;
import org.example.clinic.service.RescheduleOfferView;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
public class RescheduleOfferDaoImpl implements RescheduleOfferDao {
    private final JdbcTemplate jdbc;

    @Autowired
    public RescheduleOfferDaoImpl(DataSource dataSource) {
        this(new JdbcTemplate(dataSource));
    }

    RescheduleOfferDaoImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private final org.springframework.jdbc.core.RowMapper<RescheduleOffer> rowMapper = (rs, rowNum) ->
            RescheduleOffer.builder()
                    .id(rs.getInt("id"))
                    .appointmentId(rs.getInt("appointment_id"))
                    .scheduleId(rs.getInt("schedule_id"))
                    .offerDate(rs.getDate("offer_date").toLocalDate())
                    .status(RescheduleOfferStatus.valueOf(rs.getString("status")))
                    .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
                    .expiresAt(rs.getTimestamp("expires_at").toLocalDateTime())
                    .build();

    @Override
    public void save(RescheduleOffer offer) {
        String sql = "INSERT INTO reschedule_offers (appointment_id,schedule_id,offer_date,status,created_at,expires_at) "
                + "VALUES (?,?,?,'OFFERED',?,?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            statement.setInt(1, offer.getAppointmentId());
            statement.setInt(2, offer.getScheduleId());
            statement.setDate(3, Date.valueOf(offer.getOfferDate()));
            statement.setTimestamp(4, Timestamp.valueOf(offer.getCreatedAt()));
            statement.setTimestamp(5, Timestamp.valueOf(offer.getExpiresAt()));
            return statement;
        }, keyHolder);
        offer.setId(keyHolder.getKey().intValue());
        offer.setStatus(RescheduleOfferStatus.OFFERED);
    }

    @Override
    public Optional<RescheduleOffer> findById(Integer id) {
        return jdbc.query("SELECT * FROM reschedule_offers WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public Optional<RescheduleOffer> lockById(Integer id) {
        return jdbc.query("SELECT * FROM reschedule_offers WHERE id=? FOR UPDATE", rowMapper, id).stream().findFirst();
    }

    @Override
    public Optional<Integer> findPatientId(Integer offerId) {
        return jdbc.query("SELECT a.patient_id FROM reschedule_offers o JOIN appointments a ON a.id=o.appointment_id "
                        + "WHERE o.id=?", (rs, rowNum) -> rs.getInt("patient_id"), offerId).stream().findFirst();
    }

    @Override
    public List<RescheduleOfferView> findOpenByAppointmentIds(Collection<Integer> appointmentIds,
                                                              java.time.LocalDateTime now) {
        if (appointmentIds == null || appointmentIds.isEmpty()) return List.of();
        String placeholders = String.join(",", Collections.nCopies(appointmentIds.size(), "?"));
        List<Object> parameters = new ArrayList<>(appointmentIds);
        parameters.add(Timestamp.valueOf(now));
        String sql = "SELECT o.id,o.appointment_id,o.schedule_id,o.offer_date,o.expires_at, "
                + "s.doctor_id,s.start_time,s.end_time,d.name AS doctor_name "
                + "FROM reschedule_offers o JOIN doctor_schedules s ON s.id=o.schedule_id "
                + "JOIN doctors d ON d.id=s.doctor_id JOIN appointments a ON a.id=o.appointment_id "
                + "WHERE o.appointment_id IN (" + placeholders + ") "
                + "AND o.status='OFFERED' AND o.expires_at>? "
                + "ORDER BY o.appointment_id,o.offer_date,s.start_time,(s.doctor_id<>a.doctor_id),d.name";
        return jdbc.query(sql, (rs, rowNum) -> new RescheduleOfferView(
                rs.getInt("id"), rs.getInt("appointment_id"), rs.getInt("schedule_id"),
                rs.getDate("offer_date").toLocalDate(), rs.getTime("start_time").toLocalTime(),
                rs.getTime("end_time").toLocalTime(), rs.getInt("doctor_id"), rs.getString("doctor_name"),
                rs.getTimestamp("expires_at").toLocalDateTime()), parameters.toArray());
    }

    @Override
    public long countOpenByAppointmentIds(Collection<Integer> appointmentIds, java.time.LocalDateTime now) {
        if (appointmentIds == null || appointmentIds.isEmpty()) return 0;
        String placeholders = String.join(",", Collections.nCopies(appointmentIds.size(), "?"));
        List<Object> parameters = new ArrayList<>(appointmentIds);
        parameters.add(Timestamp.valueOf(now));
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM reschedule_offers WHERE appointment_id IN ("
                        + placeholders + ") AND status='OFFERED' AND expires_at>?",
                Long.class, parameters.toArray());
        return count == null ? 0 : count;
    }

    @Override
    public boolean markAccepted(Integer offerId, Integer appointmentId, java.time.LocalDateTime now) {
        return jdbc.update("UPDATE reschedule_offers SET status='ACCEPTED' WHERE id=? AND appointment_id=? "
                        + "AND status='OFFERED' AND expires_at>?",
                offerId, appointmentId, Timestamp.valueOf(now)) == 1;
    }

    @Override
    public boolean markExpired(Integer offerId, Integer appointmentId, java.time.LocalDateTime now) {
        return jdbc.update("UPDATE reschedule_offers SET status='EXPIRED' WHERE id=? AND appointment_id=? "
                        + "AND status='OFFERED' AND expires_at<=?",
                offerId, appointmentId, Timestamp.valueOf(now)) == 1;
    }

    @Override
    public boolean markUnavailable(Integer offerId, Integer appointmentId) {
        return jdbc.update("UPDATE reschedule_offers SET status='EXPIRED' WHERE id=? AND appointment_id=? "
                        + "AND status='OFFERED'",
                offerId, appointmentId) == 1;
    }

    @Override
    public int expireOffers(java.time.LocalDateTime now) {
        return jdbc.update("UPDATE reschedule_offers SET status='EXPIRED' WHERE status='OFFERED' AND expires_at<=?",
                Timestamp.valueOf(now));
    }

    @Override
    public void supersedeOfferedByAppointment(Integer appointmentId) {
        jdbc.update("UPDATE reschedule_offers SET status='SUPERSEDED' WHERE appointment_id=? AND status='OFFERED'",
                appointmentId);
    }
}
