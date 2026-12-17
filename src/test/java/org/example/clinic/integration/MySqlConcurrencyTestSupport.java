package org.example.clinic.integration;

import org.example.clinic.config.ClinicTime;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.AppointmentType;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.Specialization;
import org.example.clinic.service.AppointmentBookingService;
import org.example.clinic.service.AppointmentService;
import org.example.clinic.service.AppointmentChangeService;
import org.example.clinic.service.PaymentOrderService;
import org.example.clinic.service.QueueService;
import org.example.clinic.service.DoctorTimeOffService;
import org.example.clinic.service.ForcedRescheduleService;
import org.example.clinic.service.RescheduleOfferService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ContextConfiguration;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ContextConfiguration(initializers = MySqlTestDatabaseUrlGuard.class)
abstract class MySqlConcurrencyTestSupport {
    protected static final int FIXTURE_QUOTA = 20;
    protected static final int FIXTURE_PATIENT_COUNT = 20;
    protected static final LocalTime SLOT_START = LocalTime.of(9, 0);
    protected static final LocalTime SLOT_END = LocalTime.of(12, 0);
    private static final int THREAD_READY_TIMEOUT_SECONDS = 60;
    private static final int FUTURE_TIMEOUT_SECONDS = 90;

    private static final Pattern CREATE_DATABASE_STATEMENT = Pattern.compile(
            "(?is)CREATE\\s+DATABASE\\s+IF\\s+NOT\\s+EXISTS\\s+clinic\\s+"
                    + "CHARACTER\\s+SET\\s+utf8mb4\\s+COLLATE\\s+utf8mb4_unicode_ci\\s*;");
    private static final Pattern USE_DATABASE_STATEMENT = Pattern.compile("(?is)USE\\s+clinic\\s*;");

    @Autowired
    protected DataSource dataSource;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected ClinicTime clinicTime;
    @Autowired
    protected AppointmentBookingService bookingService;
    @Autowired
    protected AppointmentService appointmentService;
    @Autowired
    protected AppointmentChangeService appointmentChangeService;
    @Autowired
    protected DoctorTimeOffService doctorTimeOffService;
    @Autowired
    protected ForcedRescheduleService forcedRescheduleService;
    @Autowired
    protected RescheduleOfferService rescheduleOfferService;
    @Autowired
    protected QueueService queueService;

    @MockBean
    protected PaymentOrderService paymentOrderService;

    protected int doctorId;
    protected int scheduleId;
    protected int serviceId;
    protected List<Integer> patientIds;
    protected LocalDate slotDate;

    @BeforeAll
    void recreateGuardedTestSchemaAndInsertFixtures() throws IOException, SQLException {
        dropAllTablesAfterDatabaseNameCheck();
        recreateSchemaWithoutDatabaseStatements();
        insertFixtures();
    }

    @BeforeEach
    void clearAppointmentsAndQueuesAndStubPaymentBoundary() {
        jdbc.update("DELETE FROM reschedule_offers");
        jdbc.update("DELETE FROM doctor_time_off");
        jdbc.update("DELETE FROM payment_orders");
        jdbc.update("DELETE FROM queue");
        jdbc.update("DELETE FROM appointments");
        jdbc.update("UPDATE doctor_schedules SET quota=? WHERE id=?", FIXTURE_QUOTA, scheduleId);
        when(paymentOrderService.createAppointmentOrder(any()))
                .thenAnswer(invocation -> PaymentOrder.builder().id(9001).build());
    }

    protected Appointment newBooking(int patientId) {
        return Appointment.builder()
                .patientId(patientId)
                .serviceId(serviceId)
                .serviceNameSnapshot("Concurrency test service")
                .servicePriceSnapshot(new java.math.BigDecimal("50.00"))
                .type(AppointmentType.SPECIALIST)
                .specialization(Specialization.GENERAL)
                .build();
    }

    protected void setScheduleQuota(int quota) {
        jdbc.update("UPDATE doctor_schedules SET quota=? WHERE id=?", quota, scheduleId);
    }

    protected long countActiveAppointments() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM appointments "
                        + "WHERE schedule_id=? AND date=? AND status <> 'CANCELLED'",
                Long.class, scheduleId, Date.valueOf(slotDate));
        return count == null ? 0 : count;
    }

    protected List<Integer> activeSeatNumbers() {
        return jdbc.queryForList("SELECT seat_no FROM appointments "
                        + "WHERE schedule_id=? AND date=? AND status <> 'CANCELLED' ORDER BY seat_no",
                Integer.class, scheduleId, Date.valueOf(slotDate));
    }

    protected int insertConfirmedAppointment(int patientId, int seatNo) throws SQLException {
        insertAppointmentWithJdbc(patientId, seatNo, AppointmentStatus.CONFIRMED);
        return jdbc.queryForObject("SELECT id FROM appointments WHERE patient_id=? AND schedule_id=? AND date=? "
                        + "ORDER BY id DESC LIMIT 1",
                Integer.class, patientId, scheduleId, Date.valueOf(slotDate));
    }

    protected void insertAppointmentWithJdbc(int patientId, int seatNo, AppointmentStatus status) throws SQLException {
        String sql = "INSERT INTO appointments (patient_id, doctor_id, type, specialization, `date`, time, "
                + "end_time, schedule_id, seat_no, service_id, service_name_snapshot, service_price_snapshot, status) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, patientId);
            statement.setInt(2, doctorId);
            statement.setString(3, AppointmentType.SPECIALIST.name());
            statement.setString(4, Specialization.GENERAL.name());
            statement.setDate(5, Date.valueOf(slotDate));
            statement.setTime(6, java.sql.Time.valueOf(SLOT_START));
            statement.setTime(7, java.sql.Time.valueOf(SLOT_END));
            statement.setInt(8, scheduleId);
            statement.setInt(9, seatNo);
            statement.setInt(10, serviceId);
            statement.setString(11, "Concurrency test service");
            statement.setBigDecimal(12, new java.math.BigDecimal("50.00"));
            statement.setString(13, status.name());
            statement.executeUpdate();
        }
    }

    protected <T> List<T> runTogether(int threadCount, IntFunction<T> operation) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>(threadCount);
        try {
            for (int index = 0; index < threadCount; index++) {
                int workerIndex = index;
                Callable<T> task = () -> {
                    ready.countDown();
                    if (!start.await(THREAD_READY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start the concurrency test task.");
                    }
                    return operation.apply(workerIndex);
                };
                futures.add(executor.submit(task));
            }

            boolean allReady = ready.await(THREAD_READY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            start.countDown();
            assertThat(allReady).as("all test threads should be ready before the race starts").isTrue();

            List<T> results = new ArrayList<>(threadCount);
            for (Future<T> future : futures) {
                results.add(future.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(THREAD_READY_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .as("concurrency test worker threads should terminate")
                    .isTrue();
        }
    }

    private void dropAllTablesAfterDatabaseNameCheck() throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            String currentDatabase;
            try (ResultSet resultSet = statement.executeQuery("SELECT DATABASE()")) {
                if (!resultSet.next()) {
                    throw new IllegalStateException("Could not verify the integration-test database name.");
                }
                currentDatabase = resultSet.getString(1);
            }
            if (currentDatabase == null || !currentDatabase.endsWith("_it")) {
                throw new IllegalStateException("Refusing destructive concurrency-test setup: connected database '"
                        + currentDatabase + "' must end with '_it'. Use an empty database such as clinic_it.");
            }

            statement.execute("SET FOREIGN_KEY_CHECKS=0");
            try {
                List<String> tableNames = new ArrayList<>();
                try (ResultSet resultSet = statement.executeQuery("SELECT TABLE_NAME FROM information_schema.TABLES "
                        + "WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE'")) {
                    while (resultSet.next()) tableNames.add(resultSet.getString(1));
                }
                for (String tableName : tableNames) {
                    statement.execute("DROP TABLE IF EXISTS `" + tableName.replace("`", "``") + "`");
                }
            } finally {
                statement.execute("SET FOREIGN_KEY_CHECKS=1");
            }
        }
    }

    private void recreateSchemaWithoutDatabaseStatements() throws IOException, SQLException {
        String schema = Files.readString(Path.of("database", "schema.sql"), StandardCharsets.UTF_8);
        var createDatabaseMatcher = CREATE_DATABASE_STATEMENT.matcher(schema);
        var useDatabaseMatcher = USE_DATABASE_STATEMENT.matcher(schema);
        if (!createDatabaseMatcher.find() || !useDatabaseMatcher.find()) {
            throw new IllegalStateException("Could not find the expected CREATE DATABASE and USE statements in schema.sql.");
        }
        String safeSchema = CREATE_DATABASE_STATEMENT.matcher(schema).replaceFirst("");
        safeSchema = USE_DATABASE_STATEMENT.matcher(safeSchema).replaceFirst("");
        byte[] scriptBytes = safeSchema.getBytes(StandardCharsets.UTF_8);
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new ByteArrayResource(scriptBytes), StandardCharsets.UTF_8));
        }
    }

    private void insertFixtures() {
        int doctorUserId = insertUser("IT Doctor", "doctor@concurrency.invalid", "DOCTOR");
        jdbc.update("INSERT INTO doctors (user_id, name, specialization, is_active) VALUES (?,?,?,TRUE)",
                doctorUserId, "IT Doctor", Specialization.GENERAL.name());
        doctorId = jdbc.queryForObject("SELECT id FROM doctors WHERE user_id=?", Integer.class, doctorUserId);

        slotDate = clinicTime.today().plusDays(2);
        jdbc.update("INSERT INTO doctor_schedules (doctor_id, day_of_week, start_time, end_time, quota) "
                        + "VALUES (?,?,?,?,?)",
                doctorId, slotDate.getDayOfWeek().name(), java.sql.Time.valueOf(SLOT_START),
                java.sql.Time.valueOf(SLOT_END), FIXTURE_QUOTA);
        scheduleId = jdbc.queryForObject("SELECT id FROM doctor_schedules WHERE doctor_id=?", Integer.class, doctorId);

        jdbc.update("INSERT INTO clinic_services (code, name, type, specialization, price, duration_minutes, is_active) "
                        + "VALUES (?,?,?,?,?,?,TRUE)",
                "IT-GENERAL", "IT General Consultation", "SPECIALIST", Specialization.GENERAL.name(),
                new java.math.BigDecimal("50.00"), 30);
        serviceId = jdbc.queryForObject("SELECT id FROM clinic_services WHERE code=?", Integer.class, "IT-GENERAL");

        List<Integer> insertedPatients = new ArrayList<>(FIXTURE_PATIENT_COUNT);
        for (int index = 1; index <= FIXTURE_PATIENT_COUNT; index++) {
            insertedPatients.add(insertUser("IT Patient " + index,
                    "patient-" + index + "@concurrency.invalid", "PATIENT"));
        }
        patientIds = List.copyOf(insertedPatients);
    }

    private int insertUser(String name, String email, String role) {
        jdbc.update("INSERT INTO users (name, email, password, role) VALUES (?,?,?,?)",
                name, email, "integration-test-hash", role);
        return jdbc.queryForObject("SELECT id FROM users WHERE email=?", Integer.class, email);
    }
}
