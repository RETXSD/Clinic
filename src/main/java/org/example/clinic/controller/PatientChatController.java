package org.example.clinic.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.example.clinic.entity.ClinicOffering;
import org.example.clinic.security.ClinicPrincipal;
import org.example.clinic.service.AssistantAnswer;
import org.example.clinic.service.ChatRateLimitService;
import org.example.clinic.service.ClinicOfferingService;
import org.example.clinic.service.DeepSeekChatService;
import org.example.clinic.service.DeepSeekChatService.ChatTurn;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@RestController
@Validated
@RequestMapping("/patient/api/chat")
public class PatientChatController {

    private static final Logger logger = LoggerFactory.getLogger(PatientChatController.class);
    private static final String CPR_REPLY = "If this is happening now, ask someone to call 119 for medical assistance or 112 for an integrated emergency call where available. Ask someone to bring an AED if one is available and follow the operator's instructions.\n\nFor an adult or teenager who suddenly becomes unresponsive and is not breathing normally or is only gasping, make sure the area is safe, place them on a firm surface, and begin hard, fast compressions in the center of the chest at about 100 to 120 per minute and approximately 5 cm deep. Allow the chest to return to its normal position after each compression. If you are not trained, continue chest compressions. Turn on the AED when available and follow its voice instructions.\n\nContinue until the person breathes normally, emergency responders take over, or the area becomes unsafe. CPR for infants and young children may differ. Follow the emergency operator's instructions and seek medical help immediately.";
    private static final String EMERGENCY_CONTACTS = "In Indonesia, call 119 for emergency medical assistance or 112 for an integrated emergency call where available. If you cannot connect, ask someone nearby for help and go to the nearest emergency department immediately.";
    private static final String EMERGENCY_FALLBACK = "Seek immediate help for severe chest pain, severe shortness of breath, signs of stroke such as facial drooping or slurred speech, unconsciousness or seizures, severe bleeding, or a serious allergic reaction. " + EMERGENCY_CONTACTS + " Do not drive yourself in a serious condition.";
    private static final String ASSISTANT_UNAVAILABLE = "The assistant is temporarily unavailable. Please try again shortly.";

    private final DeepSeekChatService chatService;
    private final ChatRateLimitService rateLimitService;
    private final ClinicOfferingService offeringService;

    public PatientChatController(DeepSeekChatService chatService, ChatRateLimitService rateLimitService,
                                 ClinicOfferingService offeringService) {
        this.chatService = chatService;
        this.rateLimitService = rateLimitService;
        this.offeringService = offeringService;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_ASSISTANT_USE')")
    public ResponseEntity<ChatResponse> chat(@AuthenticationPrincipal ClinicPrincipal principal,
                                             @Valid @RequestBody ChatRequest request) {
        ChatRateLimitService.Decision decision = rateLimitService.acquire(principal == null ? null : principal.getId());
        if (!decision.allowed()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(decision.retryAfterSeconds()))
                    .body(new ChatResponse(ASSISTANT_UNAVAILABLE, "INFO", null));
        }

        String message = request.message();
        if (isCprRequest(message)) {
            return ResponseEntity.ok(new ChatResponse(CPR_REPLY, "EMERGENCY", null));
        }

        try {
            AssistantAnswer answer = chatService.reply(message, request.history());
            boolean keywordEmergency = isEmergencyQuestion(message);
            String reply = answer.answer();
            if (keywordEmergency && !containsEmergencyNumber(reply)) {
                reply = reply.strip() + "\n\n" + EMERGENCY_CONTACTS;
            }
            String urgency = keywordEmergency ? "EMERGENCY" : answer.urgency();
            SuggestedBooking suggestion = keywordEmergency || "EMERGENCY".equals(urgency)
                    ? null : findSuggestedBooking(answer);
            return ResponseEntity.ok(new ChatResponse(reply, urgency, suggestion));
        } catch (DeepSeekChatService.ChatbotNotConfiguredException exception) {
            logger.warn("Patient assistant is not configured.");
            if (isEmergencyQuestion(message)) {
                return ResponseEntity.ok(new ChatResponse(EMERGENCY_FALLBACK, "EMERGENCY", null));
            }
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ChatResponse(ASSISTANT_UNAVAILABLE, "INFO", null));
        } catch (DeepSeekChatService.DeepSeekChatException exception) {
            logger.warn("Patient assistant request failed ({}).", exception.getClass().getSimpleName());
            if (isEmergencyQuestion(message)) {
                return ResponseEntity.ok(new ChatResponse(EMERGENCY_FALLBACK, "EMERGENCY", null));
            }
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new ChatResponse(ASSISTANT_UNAVAILABLE, "INFO", null));
        }
    }

    private SuggestedBooking findSuggestedBooking(AssistantAnswer answer) {
        if (answer.recommendedSpecialization() == null) return null;
        return offeringService.findAllActive().stream()
                .filter(ClinicOffering::isActive)
                .filter(offering -> offering.getSpecialization() == answer.recommendedSpecialization())
                .sorted(Comparator.comparing(ClinicOffering::getName,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .findFirst()
                .map(offering -> new SuggestedBooking(offering.getId(), offering.getName()))
                .orElse(null);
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

    public record ChatRequest(
            @NotBlank @Size(max = 1200) String message,
            List<ChatTurn> history) {}

    public record ChatResponse(String reply, String urgency, SuggestedBooking suggestedBooking) {}

    public record SuggestedBooking(Integer offeringId, String offeringName) {}
}
