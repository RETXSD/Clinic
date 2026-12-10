package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionItem {
    private Integer id;
    private Integer transactionId;
    private Integer medicineId;
    private Integer quantity;
    private BigDecimal unitPrice;   // price snapshot at time of purchase
    private BigDecimal subtotal;    // quantity × unitPrice

    // Transient join field
    private String medicineName;
}
