package org.example.clinic.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeepSeekChatServiceHttpTest {
    private static final String API_KEY = "test-only-secret-key";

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
    void validReplyIsReturned() {
        server.setHandler(exchange -> LocalHttpServer.respond(exchange, 200,
                "{\"choices\":[{\"message\":{\"content\":\"The clinic opens at 9.\"}}]}"));

        assertThat(service().reply("When does the clinic open?", List.of()))
                .isEqualTo("The clinic opens at 9.");
    }

    @Test
    void http401429And500BecomeSafeDeepSeekExceptions() {
        for (int status : List.of(401, 429, 500)) {
            server.setHandler(exchange -> LocalHttpServer.respond(exchange, status, "upstream details"));
            assertFailureDoesNotExposeApiKey();
        }
    }

    @Test
    void readTimeoutBecomesSafeDeepSeekException() {
        server.setHandler(exchange -> {
            try {
                Thread.sleep(1600);
                LocalHttpServer.respond(exchange, 200,
                        "{\"choices\":[{\"message\":{\"content\":\"late reply\"}}]}");
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // The client has already timed out and closed the exchange.
            }
        });

        assertFailureDoesNotExposeApiKey();
    }

    @Test
    void malformedMissingChoicesAndBlankContentBecomeSafeDeepSeekExceptions() {
        for (String body : List.of(
                "{malformed json",
                "{\"id\":\"reply-without-choices\"}",
                "{\"choices\":[{\"message\":{\"content\":\"   \"}}]}")) {
            server.setHandler(exchange -> LocalHttpServer.respond(exchange, 200, body));
            assertFailureDoesNotExposeApiKey();
        }
    }

    @Test
    void connectionRefusedBecomesSafeDeepSeekException() {
        DeepSeekChatService chatService = service();
        server.close();

        assertFailureDoesNotExposeApiKey(chatService);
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

    private void assertFailureDoesNotExposeApiKey() {
        assertFailureDoesNotExposeApiKey(service());
    }

    private void assertFailureDoesNotExposeApiKey(DeepSeekChatService chatService) {
        assertThatThrownBy(() -> chatService.reply("hello", List.of()))
                .isInstanceOf(DeepSeekChatService.DeepSeekChatException.class)
                .hasMessageNotContaining(API_KEY);
    }
}
