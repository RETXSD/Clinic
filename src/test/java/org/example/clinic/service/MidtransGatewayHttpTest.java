package org.example.clinic.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clinic.config.PaymentExpirySettings;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.PaymentOrderItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MidtransGatewayHttpTest {
    private static final String SERVER_KEY = "test-only-midtrans-key";
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicReference<String> receivedAuthorization = new AtomicReference<>();
    private final AtomicReference<String> receivedBody = new AtomicReference<>();

    private LocalHttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = new LocalHttpServer();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    @Test
    void snapSuccessUsesBasicAuthorizationAndConfiguredExpiry() throws Exception {
        server.setHandler(exchange -> {
            receivedAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            LocalHttpServer.respond(exchange, 200,
                    "{\"token\":\"snap-token\",\"redirect_url\":\"https://checkout.invalid/pay\"}");
        });

        MidtransGateway.SnapResult result = gateway(37).createSnap(order(),
                new MidtransGateway.PaymentAttemptContext("IT-order-1"), items(), "Test Patient", "patient@example.invalid");

        assertThat(result).isEqualTo(new MidtransGateway.SnapResult("snap-token", "https://checkout.invalid/pay"));
        assertThat(receivedAuthorization.get()).isEqualTo("Basic " + Base64.getEncoder()
                .encodeToString((SERVER_KEY + ":").getBytes(StandardCharsets.UTF_8)));
        JsonNode payload = objectMapper.readTree(receivedBody.get());
        assertThat(payload.path("expiry").path("unit").asText()).isEqualTo("minute");
        assertThat(payload.path("expiry").path("duration").asInt()).isEqualTo(37);
    }

    @Test
    void snap4xxAnd5xxBecomeMidtransExceptions() {
        for (int status : List.of(400, 422, 500, 503)) {
            server.setHandler(exchange -> LocalHttpServer.respond(exchange, status, "provider error"));
            assertSnapFailure();
        }
    }

    @Test
    void snapTimeoutAndMalformedBodyBecomeMidtransExceptions() {
        server.setHandler(exchange -> delayThenRespond(exchange));
        assertSnapFailure();

        server.setHandler(exchange -> LocalHttpServer.respond(exchange, 200, "{malformed json"));
        assertSnapFailure();
    }

    @Test
    void status4045xxTimeoutAndMalformedBodyBecomeMidtransExceptions() {
        server.setHandler(exchange -> LocalHttpServer.respond(exchange, 404, "not found"));
        assertStatusFailure();

        server.setHandler(exchange -> LocalHttpServer.respond(exchange, 503, "provider error"));
        assertStatusFailure();

        server.setHandler(this::delayThenRespond);
        assertStatusFailure();

        server.setHandler(exchange -> LocalHttpServer.respond(exchange, 200, "{malformed json"));
        assertStatusFailure();
    }

    @Test
    void status201202And407BodiesAreReturnedForBusinessStatusHandling() throws Exception {
        for (String code : List.of("201", "202", "407")) {
            server.setHandler(exchange -> LocalHttpServer.respond(exchange, 200,
                    "{\"status_code\":\"" + code + "\",\"transaction_status\":\"pending\"}"));
            JsonNode status = gateway(37).getTransactionStatus("IT-order-1");
            assertThat(status.path("status_code").asText()).isEqualTo(code);
        }
    }

    @Test
    void readTimeoutMustBePositive() {
        assertThatThrownBy(() -> new MidtransGateway(RestClient.builder(), SERVER_KEY, "sandbox",
                "http://localhost", new PaymentExpirySettings(60), 0, server.baseUrl(), server.baseUrl()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("midtrans.read-timeout-seconds");
    }

    private void assertSnapFailure() {
        assertThatThrownBy(() -> gateway(37).createSnap(order(),
                new MidtransGateway.PaymentAttemptContext("IT-order-1"), items(), null, null))
                .isInstanceOf(MidtransGateway.MidtransException.class)
                .hasMessageNotContaining(SERVER_KEY);
    }

    private void assertStatusFailure() {
        assertThatThrownBy(() -> gateway(37).getTransactionStatus("IT-order-1"))
                .isInstanceOf(MidtransGateway.MidtransException.class)
                .hasMessageNotContaining(SERVER_KEY);
    }

    private void delayThenRespond(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
        try {
            Thread.sleep(1600);
            LocalHttpServer.respond(exchange, 200, "{}");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // The client has already timed out and closed the exchange.
        }
    }

    private MidtransGateway gateway(int expiryMinutes) {
        return new MidtransGateway(RestClient.builder(), SERVER_KEY, "sandbox", "http://localhost",
                new PaymentExpirySettings(expiryMinutes), 1, server.baseUrl(), server.baseUrl());
    }

    private PaymentOrder order() {
        return PaymentOrder.builder()
                .id(23)
                .orderCode("IT-order-1")
                .totalAmount(new BigDecimal("75000"))
                .build();
    }

    private List<PaymentOrderItem> items() {
        return List.of(PaymentOrderItem.builder()
                .itemName("Consultation")
                .quantity(1)
                .unitPrice(new BigDecimal("75000"))
                .subtotal(new BigDecimal("75000"))
                .build());
    }
}
