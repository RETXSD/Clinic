package org.example.clinic.service;

import org.example.clinic.entity.Specialization;

import java.util.Set;

public record AssistantAnswer(String answer, String urgency, Specialization recommendedSpecialization) {
    private static final int MAX_ANSWER_LENGTH = 1500;
    private static final Set<String> VALID_URGENCIES = Set.of("EMERGENCY", "URGENT", "ROUTINE", "INFO");

    public AssistantAnswer {
        if (answer == null || answer.isBlank()) {
            throw new IllegalArgumentException("An assistant answer is required.");
        }
        answer = truncateAtWordBoundary(answer.strip());
        urgency = urgency != null && VALID_URGENCIES.contains(urgency) ? urgency : "INFO";
    }

    public static Specialization specializationOrNull(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Specialization.valueOf(value.strip());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String truncateAtWordBoundary(String value) {
        if (value.length() <= MAX_ANSWER_LENGTH) return value;

        int end = MAX_ANSWER_LENGTH;
        while (end > 0 && !Character.isWhitespace(value.charAt(end))) end--;
        if (end == 0) end = MAX_ANSWER_LENGTH;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) end--;
        return value.substring(0, end).stripTrailing();
    }
}
