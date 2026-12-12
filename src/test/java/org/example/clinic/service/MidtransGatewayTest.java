package org.example.clinic.service;

import org.example.clinic.config.PaymentExpirySettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class MidtransGatewayTest {

    private static final String ORDER_ID = "CL-test-order";
    private static final String STATUS_CODE = "200";
    private static final String GROSS_AMOUNT = "75000.00";
    private static final String SERVER_KEY = "unit-test-server-key";

    private MidtransGateway gateway;

    @BeforeEach
    void setUp() {
        gateway = new MidtransGateway(RestClient.builder(), SERVER_KEY, "sandbox", "http://localhost",
                new PaymentExpirySettings(60));
    }

    @Test
    void acceptsValidSha512Signature() throws Exception {
        assertThat(gateway.verifySignature(ORDER_ID, STATUS_CODE, GROSS_AMOUNT,
                signature(ORDER_ID, STATUS_CODE, GROSS_AMOUNT, SERVER_KEY))).isTrue();
    }

    @Test
    void rejectsWrongSignature() {
        assertThat(gateway.verifySignature(ORDER_ID, STATUS_CODE, GROSS_AMOUNT, "0".repeat(128))).isFalse();
    }

    @Test
    void rejectsNullSignature() {
        assertThat(gateway.verifySignature(ORDER_ID, STATUS_CODE, GROSS_AMOUNT, null)).isFalse();
    }

    @Test
    void acceptsUppercaseHexSignature() throws Exception {
        String uppercaseSignature = signature(ORDER_ID, STATUS_CODE, GROSS_AMOUNT, SERVER_KEY).toUpperCase();

        assertThat(gateway.verifySignature(ORDER_ID, STATUS_CODE, GROSS_AMOUNT, uppercaseSignature)).isTrue();
    }

    @Test
    void snapExpiryPayloadUsesConfiguredMinutes() {
        MidtransGateway configuredGateway = new MidtransGateway(RestClient.builder(), SERVER_KEY,
                "sandbox", "http://localhost", new PaymentExpirySettings(37));

        assertThat(configuredGateway.expiryPayload())
                .containsEntry("unit", "minute")
                .containsEntry("duration", 37);
    }

    private String signature(String orderId, String statusCode, String grossAmount, String serverKey) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-512")
                .digest((orderId + statusCode + grossAmount + serverKey).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
