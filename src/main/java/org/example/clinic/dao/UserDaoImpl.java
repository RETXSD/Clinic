package org.example.clinic.dao;

import org.example.clinic.entity.Role;
import org.example.clinic.entity.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/**
 * UserDaoImpl — JDBC implementation of UserDao (DAO Pattern).
 */
@Repository
public class UserDaoImpl implements UserDao {

    private final JdbcTemplate jdbc;

    public UserDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<User> rowMapper = (rs, rowNum) -> User.builder()
            .id(rs.getInt("id"))
            .name(rs.getString("name"))
            .email(rs.getString("email"))
            .password(rs.getString("password"))
            .role(Role.valueOf(rs.getString("role")))
            .createdAt(rs.getTimestamp("created_at").toLocalDateTime())
            .build();

    @Override
    public void save(User user) {
        String sql = "INSERT INTO users (name, email, password, role) VALUES (?, ?, ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, user.getName());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getPassword());
            ps.setString(4, user.getRole().name());
            return ps;
        }, keyHolder);
        user.setId(keyHolder.getKey().intValue());
    }

    @Override
    public void update(User user) {
        jdbc.update("UPDATE users SET name=?, email=?, password=?, role=? WHERE id=?",
                user.getName(), user.getEmail(), user.getPassword(), user.getRole().name(), user.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM users WHERE id=?", id);
    }

    @Override
    public Optional<User> findById(Integer id) {
        List<User> result = jdbc.query("SELECT * FROM users WHERE id=?", rowMapper, id);
        return result.stream().findFirst();
    }

    @Override
    public List<User> findAll() {
        return jdbc.query("SELECT * FROM users ORDER BY created_at DESC", rowMapper);
    }

    @Override
    public Optional<User> findByEmail(String email) {
        List<User> result = jdbc.query("SELECT * FROM users WHERE email=?", rowMapper, email);
        return result.stream().findFirst();
    }

    @Override
    public boolean existsByEmail(String email) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email=?", Integer.class, email);
        return count != null && count > 0;
    }
}
