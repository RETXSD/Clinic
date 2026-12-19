package org.example.clinic.dao;

import org.example.clinic.entity.PaymentCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;

@Repository
public class PaymentCallbackDaoImpl implements PaymentCallbackDao {
    private final JdbcTemplate jdbc;

    public PaymentCallbackDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    public void save(PaymentCallback callback) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO payment_callbacks
                      (received_at, gateway_order_id, transaction_status, status_code,
                       signature_valid, outcome, remote_addr)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setTimestamp(1, Timestamp.valueOf(callback.receivedAt()));
            statement.setString(2, callback.gatewayOrderId());
            statement.setString(3, callback.transactionStatus());
            statement.setString(4, callback.statusCode());
            statement.setBoolean(5, callback.signatureValid());
            statement.setString(6, callback.outcome());
            statement.setString(7, callback.remoteAddr());
            return statement;
        }, keyHolder);
    }

    @Override
    public List<PaymentCallback> findLatest(int limit) {
        return jdbc.query("""
                SELECT id, received_at, gateway_order_id, transaction_status, status_code,
                       signature_valid, outcome, remote_addr
                FROM payment_callbacks
                ORDER BY received_at DESC, id DESC
                LIMIT ?
                """, (rs, rowNum) -> new PaymentCallback(
                rs.getInt("id"), rs.getTimestamp("received_at").toLocalDateTime(),
                rs.getString("gateway_order_id"), rs.getString("transaction_status"),
                rs.getString("status_code"), rs.getBoolean("signature_valid"),
                rs.getString("outcome"), rs.getString("remote_addr")), limit);
    }
}
