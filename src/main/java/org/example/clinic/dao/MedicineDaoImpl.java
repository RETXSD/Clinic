package org.example.clinic.dao;

import org.example.clinic.entity.Medicine;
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
public class MedicineDaoImpl implements MedicineDao {

    private final JdbcTemplate jdbc;

    public MedicineDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<Medicine> rowMapper = (rs, rowNum) -> Medicine.builder()
            .id(rs.getInt("id"))
            .name(rs.getString("name"))
            .unit(rs.getString("unit"))
            .price(rs.getBigDecimal("price"))
            .stock(rs.getInt("stock"))
            .reservedStock(rs.getInt("reserved_stock"))
            .build();

    @Override
    public void save(Medicine m) {
        String sql = "INSERT INTO medicines (name, unit, price, stock) VALUES (?,?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, m.getName());
            ps.setString(2, m.getUnit());
            ps.setBigDecimal(3, m.getPrice());
            ps.setInt(4, m.getStock());
            return ps;
        }, kh);
        m.setId(kh.getKey().intValue());
    }

    @Override
    public void update(Medicine m) {
        jdbc.update("UPDATE medicines SET name=?, unit=?, price=?, stock=? WHERE id=?",
                m.getName(), m.getUnit(), m.getPrice(), m.getStock(), m.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM medicines WHERE id=?", id);
    }

    @Override
    public Optional<Medicine> findById(Integer id) {
        return jdbc.query("SELECT * FROM medicines WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<Medicine> findAll() {
        return jdbc.query("SELECT * FROM medicines ORDER BY name", rowMapper);
    }

    @Override
    public List<Medicine> findLowStock(int threshold) {
        return jdbc.query("SELECT * FROM medicines WHERE stock-reserved_stock <= ? ORDER BY stock-reserved_stock ASC", rowMapper, threshold);
    }

    @Override
    public void updateStock(Integer id, int newStock) {
        int changed = jdbc.update("UPDATE medicines SET stock=? WHERE id=? AND stock>=reserved_stock AND ?>=reserved_stock", newStock, id, newStock);
        if (changed == 0) throw new IllegalArgumentException("Stock cannot be lower than reserved stock.");
    }

    @Override
    public boolean reserveStock(Integer id, int quantity) {
        return jdbc.update("UPDATE medicines SET reserved_stock=reserved_stock+? WHERE id=? AND stock-reserved_stock>=?", quantity, id, quantity) == 1;
    }

    @Override
    public void releaseReservedStock(Integer id, int quantity) {
        jdbc.update("UPDATE medicines SET reserved_stock=GREATEST(0, reserved_stock-?) WHERE id=?", quantity, id);
    }

    @Override
    public void consumeReservedStock(Integer id, int quantity) {
        int changed = jdbc.update("UPDATE medicines SET stock=stock-?, reserved_stock=reserved_stock-? WHERE id=? AND stock>=? AND reserved_stock>=?",
                quantity, quantity, id, quantity, quantity);
        if (changed == 0) throw new IllegalStateException("Reserved medicine stock is no longer available.");
    }
}
