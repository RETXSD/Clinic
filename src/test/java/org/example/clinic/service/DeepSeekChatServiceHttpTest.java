package org.example.clinic.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clinic.entity.Specialization;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
