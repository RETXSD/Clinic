package org.example.clinic.dao;

import org.example.clinic.entity.Notification;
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
public class NotificationDaoImpl implements NotificationDao {

    private final JdbcTemplate jdbc;

    public NotificationDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<Notification> rowMapper = (rs, rowNum) -> Notification.builder()
            .id(rs.getInt("id"))
            .userId(rs.getInt("user_id"))
            .message(rs.getString("message"))
            .read(rs.getBoolean("is_read"))
            .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
            .build();

    @Override
    public void save(Notification n) {
        String sql = "INSERT INTO notifications (user_id, message, is_read) VALUES (?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, n.getUserId());
            ps.setString(2, n.getMessage());
            ps.setBoolean(3, n.isRead());
            return ps;
        }, kh);
        n.setId(kh.getKey().intValue());
    }

    @Override
    public void update(Notification n) {
        jdbc.update("UPDATE notifications SET is_read=? WHERE id=?", n.isRead(), n.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM notifications WHERE id=?", id);
    }

    @Override
    public Optional<Notification> findById(Integer id) {
        return jdbc.query("SELECT * FROM notifications WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<Notification> findAll() {
        return jdbc.query("SELECT * FROM notifications ORDER BY created_at DESC", rowMapper);
    }

    @Override
    public List<Notification> findByUserId(Integer userId) {
        return jdbc.query("SELECT * FROM notifications WHERE user_id=? ORDER BY created_at DESC", rowMapper, userId);
    }

    @Override
    public List<Notification> findUnreadByUserId(Integer userId) {
        return jdbc.query("SELECT * FROM notifications WHERE user_id=? AND is_read=FALSE ORDER BY created_at DESC", rowMapper, userId);
    }

    @Override
    public void markAsRead(Integer id) {
        jdbc.update("UPDATE notifications SET is_read=TRUE WHERE id=?", id);
    }

    @Override
    public void markAllAsRead(Integer userId) {
        jdbc.update("UPDATE notifications SET is_read=TRUE WHERE user_id=?", userId);
    }

    @Override
    public int countUnread(Integer userId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id=? AND is_read=FALSE",
                Integer.class, userId);
        return count != null ? count : 0;
    }
}
