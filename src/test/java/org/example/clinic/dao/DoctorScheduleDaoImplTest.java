package org.example.clinic.dao;

import org.example.clinic.entity.DayOfWeek;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorScheduleDaoImplTest {
    @Mock private JdbcTemplate jdbc;

    private DoctorScheduleDaoImpl dao;

    @BeforeEach
    void setUp() {
        dao = new DoctorScheduleDaoImpl(jdbc);
    }

    @Test
    void getsLatestEndPerDoctorAndWeekdayInOneGroupedParameterizedQuery() {
        Map<DoctorWeekdayKey, LocalTime> latestEnds = Map.of(
                new DoctorWeekdayKey(12, DayOfWeek.MONDAY), LocalTime.of(18, 0));
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers
                .<ResultSetExtractor<Map<DoctorWeekdayKey, LocalTime>>>any(), any(Object[].class)))
                .thenReturn(latestEnds);

        Map<DoctorWeekdayKey, LocalTime> result = dao.findLatestEndByDoctorIds(List.of(12, 19));

        assertThat(result).isEqualTo(latestEnds);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> parameters = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).query(sql.capture(), org.mockito.ArgumentMatchers
                .<ResultSetExtractor<Map<DoctorWeekdayKey, LocalTime>>>any(), parameters.capture());
        assertThat(sql.getValue()).contains("MAX(end_time)", "doctor_id IN (?,?)", "GROUP BY doctor_id,day_of_week");
        assertThat(parameters.getValue()).containsExactly(12, 19);
    }

    @Test
    void doesNotQueryWhenThereAreNoCandidateDoctors() {
        assertThat(dao.findLatestEndByDoctorIds(List.of())).isEmpty();
        verifyNoInteractions(jdbc);
    }
}
