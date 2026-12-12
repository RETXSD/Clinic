package org.example.clinic.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.ChatRateLimitService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.DeepSeekChatService.ChatTurn;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@Validated
@RequestMapping("/patient/api/chat")
public class PatientChatController {

    private static final Pattern UPSTREAM_STATUS = Pattern.compile("HTTP (\\d{3})");
    private static final String CPR_REPLY = "If this is happening now, ask someone to call 119 for medical assistance or 112 for an integrated emergency call where available. Ask someone to bring an AED if one is available and follow the operator's instructions.\n\nFor an adult or teenager who suddenly becomes unresponsive and is not breathing normally or is only gasping, make sure the area is safe, place them on a firm surface, and begin hard, fast compressions in the center of the chest at about 100 to 120 per minute and approximately 5 cm deep. Allow the chest to return to its normal position after each compression. If you are not trained, continue chest compressions. Turn on the AED when available and follow its voice instructions.\n\nContinue until the person breathes normally, emergency responders take over, or the area becomes unsafe. CPR for infants and young children may differ. Follow the emergency operator's instructions and seek medical help immediately.";
    private static final String EMERGENCY_CONTACTS = "In Indonesia, call 119 for emergency medical assistance or 112 for an integrated emergency call where available. If you cannot connect, ask someone nearby for help and go to the nearest emergency department immediately.";
    private static final String EMERGENCY_FALLBACK = "Seek immediate help for severe chest pain, severe shortness of breath, signs of stroke such as facial drooping or slurred speech, unconsciousness or seizures, severe bleeding, or a serious allergic reaction. " + EMERGENCY_CONTACTS + " Do not drive yourself in a serious condition.";
    private static final String RATE_LIMIT_MESSAGE = "You've sent too many messages. Please wait a moment and try again.";

    private final DeepSeekChatService chatService;
    private final ChatRateLimitService rateLimitService;

    public PatientChatController(DeepSeekChatService chatService, ChatRateLimitService rateLimitService) {
        this.chatService = chatService;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping
    public ResponseEntity<?> chat(@AuthenticationPrincipal ClinicPrincipal principal,
                                  @Valid @RequestBody ChatRequest request) {
        ChatRateLimitService.Decision decision = rateLimitService.acquire(principal == null ? null : principal.getId());
        if (!decision.allowed()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(decision.retryAfterSeconds()))
                    .body(new PatientChatExceptionHandler.ApiError(HttpStatus.TOO_MANY_REQUESTS.value(), RATE_LIMIT_MESSAGE));
        }

        String message = request.message();
        if (isCprRequest(message)) {
            return ResponseEntity.ok(new ChatResponse(CPR_REPLY));
        }

        try {
            String reply = chatService.reply(message, request.history());
            if (isEmergencyQuestion(message) && !containsEmergencyNumber(reply)) {
                reply = reply.strip() + "\n\n" + EMERGENCY_CONTACTS;
            }
            return ResponseEntity.ok(new ChatResponse(reply));
        } catch (DeepSeekChatService.ChatbotNotConfiguredException ex) {
            if (isEmergencyQuestion(message)) {
                return ResponseEntity.ok(new ChatResponse(EMERGENCY_FALLBACK));
            }
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ChatResponse("Chatbot is not configured. Set the DEEPSEEK_API_KEY environment variable and restart the application."));
        } catch (DeepSeekChatService.DeepSeekChatException ex) {
            if (isEmergencyQuestion(message)) {
                return ResponseEntity.ok(new ChatResponse(EMERGENCY_FALLBACK));
            }
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new ChatResponse(upstreamFailureMessage(ex)));
        }
    }

    private boolean isCprRequest(String message) {
        String normalized = message.toLowerCase(Locale.ROOT);
        return normalized.contains("cpr") || normalized.contains("rjp")
                || normalized.contains("resusitasi jantung") || normalized.contains("pijat jantung");
    }

    private boolean isEmergencyQuestion(String message) {
        String normalized = message.toLowerCase(Locale.ROOT);
        return normalized.contains("darurat") || normalized.contains("igd")
                || normalized.contains("cpr") || normalized.contains("rjp")
                || normalized.contains("nyeri dada") || normalized.contains("sesak napas")
                || normalized.contains("pingsan") || normalized.contains("kejang")
                || normalized.contains("stroke") || normalized.contains("perdarahan hebat")
                || normalized.contains("muntah darah") || normalized.contains("bab berdarah")
                || normalized.contains("nyeri perut hebat") || normalized.contains("alergi berat")
                || normalized.contains("sulit bernapas") || normalized.contains("bibir kebiruan")
                || normalized.contains("tidak sadar") || normalized.contains("hilang kesadaran");
    }

    private boolean containsEmergencyNumber(String reply) {
        return reply.contains("119") && reply.contains("112");
    }

    private String upstreamFailureMessage(DeepSeekChatService.DeepSeekChatException ex) {
        Matcher matcher = UPSTREAM_STATUS.matcher(ex.getMessage() == null ? "" : ex.getMessage());
        if (!matcher.find()) {
            return "Unable to contact DeepSeek right now. Please try again shortly.";
        }

        String status = matcher.group(1);
        return switch (status) {
            case "401", "403" -> "DeepSeek rejected the API key (HTTP " + status + "). Check the DEEPSEEK_API_KEY environment variable and restart the application.";
            case "402" -> "DeepSeek balance or credit is insufficient (HTTP 402). Check your DeepSeek account dashboard.";
            case "429" -> "The DeepSeek request limit has been reached (HTTP 429). Wait a moment and try again.";
            default -> "DeepSeek is currently unavailable (HTTP " + status + "). Please try again shortly.";
        };
    }

    public record ChatRequest(
            @NotBlank @Size(max = 1200) String message,
            List<ChatTurn> history) {}

    public record ChatResponse(String reply) {}
}
