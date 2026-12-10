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
public class Medicine {
    private Integer id;
    private String name;
    private String unit;       // e.g. tablet, bottle, capsule
    private BigDecimal price;
    private Integer stock;
    private Integer reservedStock;
}
