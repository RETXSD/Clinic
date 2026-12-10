package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Transaction {
    private Integer id;
    private Integer prescriptionId;
    private Integer patientId;
    private Integer receptionistId;
    private BigDecimal totalAmount;
    private LocalDateTime paidAt;

    // Transient join fields
    private String patientName;
    private List<TransactionItem> items;
}
