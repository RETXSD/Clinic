package org.example.clinic.dao;

import org.example.clinic.entity.Transaction;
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
public class TransactionDaoImpl implements TransactionDao {

    private final JdbcTemplate jdbc;

    public TransactionDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<Transaction> rowMapper = (rs, rowNum) -> Transaction.builder()
            .id(rs.getInt("id"))
            .prescriptionId(rs.getInt("prescription_id"))
            .patientId(rs.getInt("patient_id"))
            .receptionistId(rs.getInt("receptionist_id"))
            .totalAmount(rs.getBigDecimal("total_amount"))
            .paidAt(rs.getTimestamp("paid_at").toLocalDateTime())
            .build();

    @Override
    public void save(Transaction t) {
        String sql = "INSERT INTO transactions (prescription_id, patient_id, receptionist_id, total_amount) VALUES (?,?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, t.getPrescriptionId());
            ps.setInt(2, t.getPatientId());
            ps.setInt(3, t.getReceptionistId());
            ps.setBigDecimal(4, t.getTotalAmount());
            return ps;
        }, kh);
        t.setId(kh.getKey().intValue());
    }

    @Override
    public void update(Transaction t) {
        jdbc.update("UPDATE transactions SET total_amount=? WHERE id=?", t.getTotalAmount(), t.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM transactions WHERE id=?", id);
    }

    @Override
    public Optional<Transaction> findById(Integer id) {
        return jdbc.query("SELECT * FROM transactions WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<Transaction> findAll() {
        return jdbc.query("SELECT * FROM transactions ORDER BY paid_at DESC", rowMapper);
    }

    @Override
    public List<Transaction> findByPatientId(Integer patientId) {
        return jdbc.query("SELECT * FROM transactions WHERE patient_id=? ORDER BY paid_at DESC", rowMapper, patientId);
    }

    @Override
    public List<Transaction> findByReceptionistId(Integer receptionistId) {
        return jdbc.query("SELECT * FROM transactions WHERE receptionist_id=? ORDER BY paid_at DESC", rowMapper, receptionistId);
    }
}
