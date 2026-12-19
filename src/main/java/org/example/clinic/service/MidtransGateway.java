package org.example.clinic.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.clinic.config.PaymentExpirySettings;
import org.example.clinic.entity.PaymentOrder;
import org.example.clinic.entity.PaymentOrderItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MidtransGateway {
    private static final Logger logger = LoggerFactory.getLogger(MidtransGateway.class);
    private final RestClient snapClient;
    private final RestClient statusClient;
    private final String serverKey;
    private final String publicUrl;
    private final PaymentExpirySettings expirySettings;
    private final String mode;

    public MidtransGateway(RestClient.Builder builder,
                           String serverKey,
                           String mode,
                           String publicUrl,
                           PaymentExpirySettings expirySettings) {
        this(builder, serverKey, mode, publicUrl, expirySettings, 20, "", "");
    }

    @Autowired
    public MidtransGateway(RestClient.Builder builder,
                           @Value("${midtrans.server-key:}") String serverKey,
                           @Value("${midtrans.mode:sandbox}") String mode,
                           @Value("${midtrans.public-url:http://localhost:8081}") String publicUrl,
                           PaymentExpirySettings expirySettings,
                           @Value("${midtrans.read-timeout-seconds:20}") int readTimeoutSeconds,
                           @Value("${midtrans.snap-base-url:}") String configuredSnapBaseUrl,
                           @Value("${midtrans.api-base-url:}") String configuredApiBaseUrl) {
        this.serverKey = serverKey == null ? "" : serverKey.trim();
        this.publicUrl = publicUrl.replaceAll("/$", "");
        this.expirySettings = expirySettings;
        if (readTimeoutSeconds < 1) {
            throw new IllegalArgumentException("midtrans.read-timeout-seconds must be at least 1.");
        }
        boolean production = "production".equalsIgnoreCase(mode);
        this.mode = production ? "production" : "sandbox";
        String defaultSnapBase = production ? "https://app.midtrans.com" : "https://app.sandbox.midtrans.com";
        String defaultApiBase = production ? "https://api.midtrans.com" : "https://api.sandbox.midtrans.com";
        String snapBase = resolveBaseUrl(configuredSnapBaseUrl, defaultSnapBase);
        String apiBase = resolveBaseUrl(configuredApiBaseUrl, defaultApiBase);
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));
        this.snapClient = builder.clone().baseUrl(snapBase).requestFactory(requestFactory).build();
        this.statusClient = builder.clone().baseUrl(apiBase).requestFactory(requestFactory).build();
        logger.info("Midtrans mode={} serverKeyConfigured={} baseUrl={} statusBaseUrl={}", this.mode,
                isConfigured(), safeBaseUrl(snapBase), safeBaseUrl(apiBase));
    }

    private String resolveBaseUrl(String configuredUrl, String defaultUrl) {
        String baseUrl = configuredUrl == null || configuredUrl.isBlank() ? defaultUrl : configuredUrl.trim();
        return baseUrl.replaceAll("/$", "");
    }

    public boolean isConfigured() {
        return !serverKey.isBlank();
    }

    public SnapResult createSnap(PaymentOrder order, PaymentAttemptContext attempt,
                                 List<PaymentOrderItem> items, String customerName, String customerEmail) {
        requireConfigured();
        List<Map<String, Object>> itemDetails = new ArrayList<>();
        for (PaymentOrderItem item : items) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("id", item.getMedicineId() == null ? order.getOrderCode() : "MED-" + item.getMedicineId());
            detail.put("price", toRupiah(item.getUnitPrice()));
            detail.put("quantity", item.getQuantity());
            detail.put("name", truncate(item.getItemName(), 50));
            itemDetails.add(detail);
        }

        Map<String, Object> transactionDetails = Map.of(
                "order_id", attempt.gatewayOrderId(),
                "gross_amount", toRupiah(order.getTotalAmount()));
        Map<String, Object> customer = new LinkedHashMap<>();
        if (customerName != null && !customerName.isBlank()) customer.put("first_name", truncate(customerName, 50));
        if (customerEmail != null && !customerEmail.isBlank()) customer.put("email", customerEmail);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("transaction_details", transactionDetails);
        payload.put("item_details", itemDetails);
        if (!customer.isEmpty()) payload.put("customer_details", customer);
        payload.put("callbacks", Map.of("finish", publicUrl + "/patient/transactions?payment=" + order.getId()));
        payload.put("expiry", expiryPayload());

        try {
            JsonNode response = snapClient.post()
                    .uri("/snap/v1/transactions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .header("Authorization", basicAuthorization())
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);
            String token = response == null ? null : response.path("token").asText(null);
            String redirectUrl = response == null ? null : response.path("redirect_url").asText(null);
            if (token == null || token.isBlank() || redirectUrl == null || redirectUrl.isBlank()) {
                logger.error("Midtrans call createSnap failed ({})", MidtransException.class.getSimpleName());
                throw new MidtransException("Midtrans did not return a checkout URL.");
            }
            return new SnapResult(token, redirectUrl);
        } catch (RestClientException ex) {
            logger.error("Midtrans call createSnap failed ({})", ex.getClass().getSimpleName());
            throw new MidtransException("Midtrans checkout could not be created.", ex);
        }
    }

    public JsonNode getTransactionStatus(String gatewayOrderId) {
        requireConfigured();
        try {
            return statusClient.get()
                    .uri("/v2/{orderId}/status", gatewayOrderId)
                    .accept(MediaType.APPLICATION_JSON)
                    .header("Authorization", basicAuthorization())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException ex) {
            logger.error("Midtrans call getTransactionStatus failed ({})", ex.getClass().getSimpleName());
            throw new MidtransException("Midtrans status could not be checked.", ex);
        }
    }

    public String mode() { return mode; }

    private String safeBaseUrl(String baseUrl) {
        try {
            URI uri = URI.create(baseUrl);
            return new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), null, null, null).toString();
        } catch (Exception ignored) {
            return "configured";
        }
    }

    public boolean verifySignature(String orderId, String statusCode, String grossAmount, String signature) {
        requireConfigured();
        try {
            String value = orderId + statusCode + grossAmount + serverKey;
            byte[] digest = java.security.MessageDigest.getInstance("SHA-512")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(String.format("%02x", b));
            return signature != null && java.security.MessageDigest.isEqual(
                    hex.toString().getBytes(StandardCharsets.US_ASCII),
                    signature.toLowerCase().getBytes(StandardCharsets.US_ASCII));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-512 is not available.", ex);
        }
    }

    public record SnapResult(String token, String redirectUrl) {}
    public record PaymentAttemptContext(String gatewayOrderId) {}

    Map<String, Object> expiryPayload() {
        return Map.of("unit", "minute", "duration", expirySettings.minutes());
    }

    private String basicAuthorization() {
        String credentials = Base64.getEncoder().encodeToString((serverKey + ":").getBytes(StandardCharsets.UTF_8));
        return "Basic " + credentials;
    }

    private int toRupiah(BigDecimal amount) {
        return amount.setScale(0, java.math.RoundingMode.UNNECESSARY).intValueExact();
    }

    private String truncate(String value, int max) {
        if (value == null) return "Clinic service";
        String clean = value.replaceAll("[\\r\\n]", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max);
    }

    private void requireConfigured() {
        if (!isConfigured()) throw new MidtransNotConfiguredException();
    }

    public static class MidtransNotConfiguredException extends RuntimeException {
        public MidtransNotConfiguredException() { super("MIDTRANS_SERVER_KEY is not configured."); }
    }

    public static class MidtransException extends RuntimeException {
        public MidtransException(String message) { super(message); }
        public MidtransException(String message, Throwable cause) { super(message, cause); }
    }
}
