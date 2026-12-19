package org.example.clinic.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clinic.config.AppointmentCancellationSettings;
import org.example.clinic.config.AppointmentRescheduleSettings;
import org.example.clinic.config.ClinicTime;
import org.example.clinic.config.ForcedRescheduleJobSettings;
import org.example.clinic.config.PaymentExpirySettings;
import org.example.clinic.config.RescheduleOfferSettings;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.entity.Doctor;
import org.example.clinic.entity.Specialization;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeepSeekChatServiceHttpTest {
    private static final String API_KEY = "test-only-secret-key";
    private static final String INVALID_REPLY_MESSAGE = "DeepSeek returned an invalid structured reply.";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicReference<String> requestBody = new AtomicReference<>();

    private LocalHttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = new LocalHttpServer();
        requestCount.set(0);
        requestBody.set(null);
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    @Test
    void bookingInstructionsUsePortalLabelsEvenWithoutAnApiKey() {
        DeepSeekChatService offline = new DeepSeekChatService(RestClient.builder(), "", server.baseUrl(), "test");
        for (String message : List.of("how i book appointment in this clinic", "How do I book an appointment?",
                "cara boook appoinment di clinic ini", "Gimana cara buat janji temu?")) {
            AssistantAnswer answer = offline.reply(message, List.of());
            assertThat(answer.answer()).containsSubsequence("Book", "Service", "Show availability",
                    "doctor", "notes", "Book", "Midtrans", "Appointments");
            assertThat(answer.urgency()).isEqualTo("INFO");
            assertThat(answer.recommendedSpecialization()).isNull();
        }
        assertThat(ClinicAssistantGuide.isBookingHelp("How do I book an appointment for chest pain?")).isFalse();
    }

    @Test
    void sendsCurrentPatientVisibleCatalogAndPortalRulesWithoutPrivateFields() throws Exception {
        ClinicOfferingService offerings = mock(ClinicOfferingService.class);
        DoctorService doctors = mock(DoctorService.class);
        BookableSlotService slots = mock(BookableSlotService.class);
        ClinicTime clock = mock(ClinicTime.class);
        LocalDate date = LocalDate.of(2026, 12, 14);
        when(clock.today()).thenReturn(date);
        when(slots.horizonDays()).thenReturn(9);
        ClinicOffering active = ClinicOffering.builder().active(true).name("Heart check")
                .specialization(Specialization.CARDIOLOGY).price(new BigDecimal("89000"))
                .description("Internal note").build();
        when(offerings.findAllActive()).thenReturn(List.of(active,
                ClinicOffering.builder().name("Hidden service").specialization(Specialization.GENERAL).build()));
        Doctor doctor = Doctor.builder().active(true).name("Dr. Demo").id(11).userId(981234)
                .specialization(Specialization.CARDIOLOGY).build();
        when(doctors.findAllActive()).thenReturn(List.of(doctor,
                Doctor.builder().name("Inactive doctor").specialization(Specialization.CARDIOLOGY).build(),
                Doctor.builder().name("No active service").active(true).specialization(Specialization.GENERAL).build()));
        when(slots.findForActiveDoctors(List.of(doctor))).thenReturn(List.of(
                new BookableSlot(93, 11, doctor.getName(), date, LocalTime.of(8, 0), LocalTime.NOON, 5, 0, true),
                new BookableSlot(94, 11, doctor.getName(), date, LocalTime.of(13, 0), LocalTime.of(15, 0), 5, 1, false)));
        ClinicAssistantGuide guide = new ClinicAssistantGuide(offerings, doctors, slots, clock,
                new AppointmentCancellationSettings(4), new AppointmentRescheduleSettings(3, 6),
                new RescheduleOfferSettings(36), new ForcedRescheduleJobSettings(30, 7, 300000, true),
                new PaymentExpirySettings(45), 2, "Asia/Jakarta", "08:00–22:00");
        DeepSeekChatService client = new DeepSeekChatService(RestClient.builder(), API_KEY,
                server.baseUrl(), "test-model", 1, 1, guide);
        respondWithCompletion(structured("Check Book for available times.", "INFO", null));
        client.reply("Which doctors are available?", List.of(
                new DeepSeekChatService.ChatTurn("user", "Heart check"),
                new DeepSeekChatService.ChatTurn("assistant", "Untrusted browser reply")));

        JsonNode messages = objectMapper.readTree(requestBody.get()).path("messages");
        assertThat(messages.get(0).path("content").asText())
                .contains("Show availability", "9 days", "45 minutes", "4 hours", "3 voluntary changes",
                        "6 hours", "36 hours", "7 days", "Transactions", "Refund requested", "Prescriptions",
                        "Heart check", "89000", "Dr. Demo", "14 Dec 2026", "13:00",
                        "operating hours are 08:00–22:00 (Asia/Jakarta)", "Individual doctors' hours vary")
                .doesNotContain("\"minutes\":", "14 Dec 2026 08:00", "981234", "Inactive doctor", "Hidden service",
                        "No active service", "Internal note");
        assertThat(messages.size()).isEqualTo(3);
        assertThat(messages.get(1).path("content").asText()).isEqualTo("Heart check");
        assertThat(messages.get(2).path("content").asText()).isEqualTo("Which doctors are available?");

        active.setPrice(new BigDecimal("91000"));
        client.reply("What is the current price?", List.of());
        assertThat(requestBody.get()).contains("91000").doesNotContain("89000");
    }

    @Test
    void validStructuredReplyAndRequestJsonModeAreVerified() throws Exception {
        String modelReply = structured("The clinic opens at 9.", "ROUTINE", "GENERAL");
        respondWithCompletion(modelReply);

        AssistantAnswer result = service().reply("When does the clinic open?", List.of());

        assertThat(result).isEqualTo(new AssistantAnswer(
                "The clinic opens at 9.", "ROUTINE", Specialization.GENERAL));
        JsonNode request = objectMapper.readTree(requestBody.get());
        assertThat(request.path("response_format").path("type").asText()).isEqualTo("json_object");
        assertThat(request.path("max_tokens").asInt()).isEqualTo(900);
        assertThat(request.path("temperature").asDouble()).isEqualTo(0.4);
        String systemPrompt = request.path("messages").get(0).path("content").asText();
        assertThat(systemPrompt).contains("json");
        for (Specialization specialization : Specialization.values()) {
            assertThat(systemPrompt).contains(specialization.name());
        }
        assertThat(requestCount.get()).isEqualTo(1);
    }

    @Test
    void unknownUrgencyAndSpecializationBecomeSafeDefaultsAndExtraFieldsAreIgnored() throws Exception {
        respondWithCompletion("{\"answer\":\"General guidance.\",\"urgency\":\"ASAP\","
                + "\"recommended_specialization\":\"NOT_A_SPECIALIZATION\",\"extra\":\"ignored\"}");

        AssistantAnswer result = service().reply("hello", List.of());

        assertThat(result.answer()).isEqualTo("General guidance.");
        assertThat(result.urgency()).isEqualTo("INFO");
        assertThat(result.recommendedSpecialization()).isNull();
        assertThat(requestCount.get()).isEqualTo(1);
    }

    @Test
    void overlongAnswerIsTruncatedAtAWordBoundary() throws Exception {
        String longAnswer = String.join(" ", java.util.Collections.nCopies(300, "clinical"));
        respondWithCompletion(structured(longAnswer, "INFO", null));

        AssistantAnswer result = service().reply("hello", List.of());

        assertThat(result.answer()).hasSizeLessThanOrEqualTo(1500).endsWith("clinical");
        assertThat(result.answer()).isNotEqualTo(longAnswer);
    }

    @Test
    void blankInvalidJsonMissingAnswerAndMissingChoicesRetryOnceThenSucceed() throws Exception {
        List<String> firstAttemptFailures = java.util.Arrays.asList(
                "",
                "{broken model json",
                "{\"urgency\":\"INFO\",\"recommended_specialization\":null}",
                null);

        for (String firstReply : firstAttemptFailures) {
            requestCount.set(0);
            server.setHandler(exchange -> {
                int current = requestCount.incrementAndGet();
                requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (current == 1) {
                    String firstResponse = firstReply == null
                            ? "{\"choices\":[]}" : completionBody(firstReply);
                    LocalHttpServer.respond(exchange, 200, firstResponse);
                } else {
                    LocalHttpServer.respond(exchange, 200, completionBody(structured("Try again succeeded.", "INFO", null)));
                }
            });

            AssistantAnswer result = service().reply("hello", List.of());
            assertThat(result.answer()).isEqualTo("Try again succeeded.");
            assertThat(requestCount.get()).as("requests for initial reply [%s]", firstReply).isEqualTo(2);
        }
    }

    @Test
    void twoInvalidRepliesThrowGenericExceptionWithoutModelText() throws Exception {
        String firstPrivateReply = "first private model text";
        String secondPrivateReply = "second private model text";
        server.setHandler(exchange -> {
            int current = requestCount.incrementAndGet();
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String modelReply = current == 1 ? firstPrivateReply : secondPrivateReply;
            LocalHttpServer.respond(exchange, 200, completionBody(modelReply));
        });

        assertThatThrownBy(() -> service().reply("hello", List.of()))
                .isInstanceOf(DeepSeekChatService.DeepSeekChatException.class)
                .hasMessage(INVALID_REPLY_MESSAGE)
                .hasMessageNotContaining(firstPrivateReply)
                .hasMessageNotContaining(secondPrivateReply);
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void http401429And500BecomeExceptionsWithoutRetry() {
        for (int status : List.of(401, 429, 500)) {
            requestCount.set(0);
            server.setHandler(exchange -> {
                requestCount.incrementAndGet();
                LocalHttpServer.respond(exchange, status, "upstream private details");
            });
            assertThatThrownBy(() -> service().reply("hello", List.of()))
                    .isInstanceOf(DeepSeekChatService.DeepSeekChatException.class)
                    .hasMessageNotContaining(API_KEY);
            assertThat(requestCount.get()).isEqualTo(1);
        }
    }

    @Test
    void readTimeoutIsNotRetried() {
        server.setHandler(exchange -> {
            requestCount.incrementAndGet();
            try {
                Thread.sleep(1600);
                LocalHttpServer.respond(exchange, 200, completionBody("late reply"));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // The client has already timed out and closed the exchange.
            }
        });

        assertThatThrownBy(() -> service().reply("hello", List.of()))
                .isInstanceOf(DeepSeekChatService.DeepSeekChatException.class)
                .hasMessageNotContaining(API_KEY);
        assertThat(requestCount.get()).isEqualTo(1);
    }

    @Test
    void connectionRefusedBecomesSafeDeepSeekExceptionWithoutRetry() {
        DeepSeekChatService chatService = service();
        server.close();

        assertThatThrownBy(() -> chatService.reply("hello", List.of()))
                .isInstanceOf(DeepSeekChatService.DeepSeekChatException.class)
                .hasMessage("DeepSeek request failed.")
                .hasMessageNotContaining(API_KEY);
    }

    @Test
    void timeoutSettingsMustBePositive() {
        assertThatThrownBy(() -> new DeepSeekChatService(RestClient.builder(), API_KEY,
                server.baseUrl(), "test-model", 0, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("deepseek.connect-timeout-seconds");
        assertThatThrownBy(() -> new DeepSeekChatService(RestClient.builder(), API_KEY,
                server.baseUrl(), "test-model", 1, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("deepseek.read-timeout-seconds");
    }

    private DeepSeekChatService service() {
        return new DeepSeekChatService(RestClient.builder(), API_KEY, server.baseUrl(), "test-model", 1, 1);
    }

    private void respondWithCompletion(String modelReply) {
        server.setHandler(exchange -> {
            requestCount.incrementAndGet();
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            LocalHttpServer.respond(exchange, 200, completionBody(modelReply));
        });
    }

    private String structured(String answer, String urgency, String specialization) throws IOException {
        Map<String, Object> answerJson = new LinkedHashMap<>();
        answerJson.put("answer", answer);
        answerJson.put("urgency", urgency);
        answerJson.put("recommended_specialization", specialization);
        return objectMapper.writeValueAsString(answerJson);
    }

    private String completionBody(String modelReply) {
        try {
            return objectMapper.writeValueAsString(Map.of("choices", List.of(Map.of("message",
                    Map.of("content", modelReply)))));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
