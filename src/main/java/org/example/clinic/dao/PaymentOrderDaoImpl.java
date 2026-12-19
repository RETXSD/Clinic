package org.example.clinic.dao;

import org.example.clinic.entity.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public class PaymentOrderDaoImpl implements PaymentOrderDao {
    private final JdbcTemplate jdbc;

    public PaymentOrderDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<PaymentOrder> orderMapper = (rs, rowNum) -> {
        Timestamp paidAt = rs.getTimestamp("paid_at");
        Timestamp refundRequestedAt = rs.getTimestamp("refund_requested_at");
        Timestamp refundedAt = rs.getTimestamp("refunded_at");
        PaymentOrder order = PaymentOrder.builder()
                .id(rs.getInt("id"))
                .orderCode(rs.getString("order_code"))
                .patientId(rs.getInt("patient_id"))
                .orderType(CommerceOrderType.valueOf(rs.getString("order_type")))
                .referenceId(rs.getInt("reference_id"))
                .description(rs.getString("description"))
                .totalAmount(rs.getBigDecimal("total_amount"))
                .status(CommerceOrderStatus.valueOf(rs.getString("status")))
                .refundStatus(RefundStatus.valueOf(rs.getString("refund_status")))
                .refundRequestedAt(refundRequestedAt == null ? null : refundRequestedAt.toLocalDateTime())
                .refundedAt(refundedAt == null ? null : refundedAt.toLocalDateTime())
                .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
                .paidAt(paidAt == null ? null : paidAt.toLocalDateTime())
                .build();
        try { order.setPatientName(rs.getString("patient_name")); } catch (java.sql.SQLException ignored) {}
        return order;
    };

    private final RowMapper<PaymentOrderItem> itemMapper = (rs, rowNum) -> PaymentOrderItem.builder()
            .id(rs.getInt("id"))
            .orderId(rs.getInt("order_id"))
            .medicineId(rs.getObject("medicine_id") == null ? null : rs.getInt("medicine_id"))
            .itemName(rs.getString("item_name"))
            .quantity(rs.getInt("quantity"))
            .unitPrice(rs.getBigDecimal("unit_price"))
            .subtotal(rs.getBigDecimal("subtotal"))
            .stockReserved(rs.getBoolean("stock_reserved"))
            .build();

    private final RowMapper<PaymentAttempt> attemptMapper = (rs, rowNum) -> {
        Timestamp paidAt = rs.getTimestamp("paid_at");
        return PaymentAttempt.builder()
                .id(rs.getInt("id"))
                .orderId(rs.getInt("order_id"))
                .gatewayOrderId(rs.getString("gateway_order_id"))
                .snapToken(rs.getString("snap_token"))
                .redirectUrl(rs.getString("redirect_url"))
                .status(PaymentAttemptStatus.valueOf(rs.getString("status")))
                .gatewayTransactionId(rs.getString("gateway_transaction_id"))
                .paymentType(rs.getString("payment_type"))
                .grossAmount(rs.getBigDecimal("gross_amount"))
                .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
                .paidAt(paidAt == null ? null : paidAt.toLocalDateTime())
                .build();
    };

    @Override
    public PaymentOrder saveOrder(PaymentOrder order) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO payment_orders (order_code, patient_id, order_type, reference_id, description, total_amount, status)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, order.getOrderCode());
            ps.setInt(2, order.getPatientId());
            ps.setString(3, order.getOrderType().name());
            ps.setInt(4, order.getReferenceId());
            ps.setString(5, order.getDescription());
            ps.setBigDecimal(6, order.getTotalAmount());
            ps.setString(7, order.getStatus().name());
            return ps;
        }, keyHolder);
        order.setId(keyHolder.getKey().intValue());
        return order;
    }

    @Override
    public void saveItem(PaymentOrderItem item) {
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO payment_order_items (order_id, medicine_id, item_name, quantity, unit_price, subtotal, stock_reserved)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """);
            ps.setInt(1, item.getOrderId());
            if (item.getMedicineId() == null) ps.setNull(2, Types.INTEGER); else ps.setInt(2, item.getMedicineId());
            ps.setString(3, item.getItemName());
            ps.setInt(4, item.getQuantity());
            ps.setBigDecimal(5, item.getUnitPrice());
            ps.setBigDecimal(6, item.getSubtotal());
            ps.setBoolean(7, item.isStockReserved());
            return ps;
        });
    }

    @Override
    public PaymentAttempt saveAttempt(PaymentAttempt attempt) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("INSERT INTO payment_attempts (order_id, gateway_order_id, status) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, attempt.getOrderId());
            ps.setString(2, attempt.getGatewayOrderId());
            ps.setString(3, attempt.getStatus().name());
            return ps;
        }, keyHolder);
        attempt.setId(keyHolder.getKey().intValue());
        return attempt;
    }

    @Override
    public void updateAttemptCheckout(PaymentAttempt attempt) {
        jdbc.update("UPDATE payment_attempts SET snap_token=?, redirect_url=?, status='PENDING' WHERE id=?",
                attempt.getSnapToken(), attempt.getRedirectUrl(), attempt.getId());
    }

    @Override
    public Optional<PaymentOrder> findById(Integer id) {
        return jdbc.query("SELECT po.*, u.name AS patient_name FROM payment_orders po JOIN users u ON u.id=po.patient_id WHERE po.id=?", orderMapper, id).stream().findFirst();
    }

    @Override
    public Optional<PaymentOrder> lockById(Integer id) {
        return jdbc.query("SELECT po.*, u.name AS patient_name FROM payment_orders po JOIN users u ON u.id=po.patient_id WHERE po.id=? FOR UPDATE", orderMapper, id).stream().findFirst();
    }

    @Override
    public Optional<PaymentOrder> findByGatewayOrderId(String gatewayOrderId) {
        return jdbc.query("""
                SELECT po.*, u.name AS patient_name FROM payment_orders po
                JOIN payment_attempts pa ON pa.order_id=po.id
                JOIN users u ON u.id=po.patient_id WHERE pa.gateway_order_id=?
                """, orderMapper, gatewayOrderId).stream().findFirst();
    }

    @Override
    public List<PaymentOrder> findByPatientId(Integer patientId) {
        return jdbc.query("SELECT po.*, u.name AS patient_name FROM payment_orders po JOIN users u ON u.id=po.patient_id WHERE po.patient_id=? ORDER BY po.created_at DESC", orderMapper, patientId);
    }

    @Override
    public List<PaymentOrder> findAll() {
        return jdbc.query("SELECT po.*, u.name AS patient_name FROM payment_orders po JOIN users u ON u.id=po.patient_id ORDER BY po.created_at DESC", orderMapper);
    }

    @Override
    public List<Integer> findUnpaidOrderIdsOlderThan(int minutes) {
        return jdbc.query("SELECT id FROM payment_orders WHERE status = 'UNPAID' "
                        + "AND created_at < NOW() - INTERVAL ? MINUTE",
                (rs, rowNum) -> rs.getInt("id"), minutes);
    }

    @Override
    public boolean isOrderOlderThan(Integer orderId, int minutes) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM payment_orders "
                        + "WHERE id=? AND created_at < NOW() - INTERVAL ? MINUTE",
                Long.class, orderId, minutes);
        return count != null && count > 0;
    }

    @Override
    public boolean isLatestAttemptOlderThan(Integer orderId, int minutes) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM payment_attempts pa "
                        + "WHERE pa.order_id=? AND pa.created_at < NOW() - INTERVAL ? MINUTE "
                        + "AND pa.id=(SELECT MAX(latest.id) FROM payment_attempts latest WHERE latest.order_id=?)",
                Long.class, orderId, minutes, orderId);
        return count != null && count > 0;
    }

    @Override
    public Optional<PaymentOrder> findByReference(String type, Integer referenceId) {
        return jdbc.query("SELECT po.*, u.name AS patient_name FROM payment_orders po JOIN users u ON u.id=po.patient_id WHERE po.order_type=? AND po.reference_id=?", orderMapper, type, referenceId).stream().findFirst();
    }

    @Override
    public Optional<PaymentOrder> lockByReference(String type, Integer referenceId) {
        return jdbc.query("""
                SELECT po.*, u.name AS patient_name FROM payment_orders po JOIN users u ON u.id=po.patient_id
                WHERE po.order_type=? AND po.reference_id=? FOR UPDATE
                """, orderMapper, type, referenceId).stream().findFirst();
    }

    @Override
    public List<PaymentOrderItem> findItems(Integer orderId) {
        return jdbc.query("SELECT * FROM payment_order_items WHERE order_id=? ORDER BY id", itemMapper, orderId);
    }

    @Override
    public Optional<PaymentAttempt> findLatestAttempt(Integer orderId) {
        return jdbc.query("SELECT * FROM payment_attempts WHERE order_id=? ORDER BY id DESC LIMIT 1", attemptMapper, orderId).stream().findFirst();
    }

    @Override
    public boolean hasUnresolvedPaymentAttempt(Integer orderId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM payment_attempts
                               WHERE order_id=? AND status IN ('CREATED','PENDING','PAID'))
                """, Boolean.class, orderId));
    }

    @Override
    public Optional<PaymentAttempt> findAttemptByGatewayOrderId(String gatewayOrderId) {
        return jdbc.query("SELECT * FROM payment_attempts WHERE gateway_order_id=?", attemptMapper, gatewayOrderId).stream().findFirst();
    }

    @Override
    public void updateAttemptStatus(Integer attemptId, PaymentAttemptStatus status, String transactionId,
                                    String paymentType, BigDecimal grossAmount, boolean paid) {
        jdbc.update("""
                UPDATE payment_attempts SET status=?, gateway_transaction_id=?, payment_type=?, gross_amount=?,
                  paid_at=CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE paid_at END WHERE id=?
                """, status.name(), transactionId, paymentType, grossAmount, paid, attemptId);
    }

    @Override
    public void updateOrderStatus(Integer orderId, String status, boolean paid) {
        jdbc.update("UPDATE payment_orders SET status=?, paid_at=CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE paid_at END WHERE id=?",
                status, paid, orderId);
    }

    @Override
    public boolean markRefundRequested(Integer orderId, java.time.LocalDateTime requestedAt) {
        return jdbc.update("UPDATE payment_orders SET refund_status='REQUESTED', refund_requested_at=? "
                        + "WHERE id=? AND refund_status='NONE'",
                Timestamp.valueOf(requestedAt), orderId) == 1;
    }

    @Override
    public boolean markRefunded(Integer orderId, java.time.LocalDateTime refundedAt) {
        return jdbc.update("UPDATE payment_orders SET refund_status='REFUNDED', refunded_at=? "
                        + "WHERE id=? AND refund_status='REQUESTED'",
                Timestamp.valueOf(refundedAt), orderId) == 1;
    }

    @Override
    public void markItemStockReserved(Integer itemId, boolean reserved) {
        jdbc.update("UPDATE payment_order_items SET stock_reserved=? WHERE id=?", reserved, itemId);
    }

    @Override
    public List<PaymentOrderItem> findReservedMedicineItems(Integer orderId) {
        return jdbc.query("SELECT * FROM payment_order_items WHERE order_id=? AND medicine_id IS NOT NULL AND stock_reserved=TRUE ORDER BY id", itemMapper, orderId);
    }
}
