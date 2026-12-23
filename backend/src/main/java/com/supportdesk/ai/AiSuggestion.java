package com.supportdesk.ai;

/**
 * Raw structured output returned by the AI model for ticket triage.
 * <p>
 * Values are kept as strings on purpose: a model can hallucinate values outside the
 * allowed domain enums, so the suggestion must be validated before use.
 */
public record AiSuggestion(String category, String priority, String sentiment) {
}
