package org.example.clinic.dao;

import org.example.clinic.entity.PrescriptionItem;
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
public class PrescriptionItemDaoImpl implements PrescriptionItemDao {

    private final JdbcTemplate jdbc;

    public PrescriptionItemDaoImpl(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    private final RowMapper<PrescriptionItem> rowMapper = (rs, rowNum) -> PrescriptionItem.builder()
            .id(rs.getInt("id"))
            .prescriptionId(rs.getInt("prescription_id"))
            .medicineId(rs.getInt("medicine_id"))
            .quantity(rs.getInt("quantity"))
            .dosageInstructions(rs.getString("dosage_instructions"))
            .build();

    @Override
    public void save(PrescriptionItem item) {
        String sql = "INSERT INTO prescription_items (prescription_id, medicine_id, quantity, dosage_instructions) VALUES (?,?,?,?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, item.getPrescriptionId());
            ps.setInt(2, item.getMedicineId());
            ps.setInt(3, item.getQuantity());
            ps.setString(4, item.getDosageInstructions());
            return ps;
        }, kh);
        item.setId(kh.getKey().intValue());
    }

    @Override
    public void update(PrescriptionItem item) {
        jdbc.update("UPDATE prescription_items SET quantity=?, dosage_instructions=? WHERE id=?",
                item.getQuantity(), item.getDosageInstructions(), item.getId());
    }

    @Override
    public void deleteById(Integer id) {
        jdbc.update("DELETE FROM prescription_items WHERE id=?", id);
    }

    @Override
    public Optional<PrescriptionItem> findById(Integer id) {
        return jdbc.query("SELECT * FROM prescription_items WHERE id=?", rowMapper, id).stream().findFirst();
    }

    @Override
    public List<PrescriptionItem> findAll() {
        return jdbc.query("SELECT * FROM prescription_items", rowMapper);
    }

    @Override
    public List<PrescriptionItem> findByPrescriptionId(Integer prescriptionId) {
        return jdbc.query("SELECT pi.*, m.name as medicine_name, m.unit as medicine_unit " +
                "FROM prescription_items pi JOIN medicines m ON m.id = pi.medicine_id " +
                "WHERE pi.prescription_id=?",
                (rs, rowNum) -> PrescriptionItem.builder()
                        .id(rs.getInt("id"))
                        .prescriptionId(rs.getInt("prescription_id"))
                        .medicineId(rs.getInt("medicine_id"))
                        .quantity(rs.getInt("quantity"))
                        .dosageInstructions(rs.getString("dosage_instructions"))
                        .medicineName(rs.getString("medicine_name"))
                        .medicineUnit(rs.getString("medicine_unit"))
                        .build(),
                prescriptionId);
    }

    @Override
    public void deleteByPrescriptionId(Integer prescriptionId) {
        jdbc.update("DELETE FROM prescription_items WHERE prescription_id=?", prescriptionId);
    }
}
