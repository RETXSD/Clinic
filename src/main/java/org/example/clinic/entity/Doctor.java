package org.example.clinic.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Doctor {
    private Integer id;
    private Integer userId;      // nullable — only when doctor has portal login
    private String name;
    private Specialization specialization;
    private boolean active;
}
