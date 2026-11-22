package com.pela.platform.adapter.out.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.shared.application.port.out.AiCallException;
import com.pela.shared.application.port.out.AiCallException.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit test thuần cho {@link GeminiLlmAdapter#outputText(JsonNode)}.
 * Gọi trực tiếp static method — không cần Spring, không cần MockRestServiceServer.
 * ObjectMapper dùng để dựng JsonNode fixture.
 */
class GeminiLlmAdapterOutputTextTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    // ─── helpers ─────────────────────────────────────────────────────────────────

    private JsonNode json(String raw) {
        try {
            return MAPPER.readTree(raw);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void assertKind(Kind expected, String rawJson) {
        assertThatThrownBy(() -> GeminiLlmAdapter.outputText(json(rawJson)))
                .isInstanceOf(AiCallException.class)
                .satisfies(ex -> assertThat(((AiCallException) ex).kind()).isEqualTo(expected));
    }

    // ─── UT-AI-01 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-01: null response → AiCallException UPSTREAM_ERROR")
    void nullResponse_upstreamError() {
        assertThatThrownBy(() -> GeminiLlmAdapter.outputText(null))
                .isInstanceOf(AiCallException.class)
                .satisfies(ex -> assertThat(((AiCallException) ex).kind()).isEqualTo(Kind.UPSTREAM_ERROR));
    }

    // ─── UT-AI-03 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-03: response có candidates rỗng ([]) → AiCallException UPSTREAM_ERROR")
    void emptyCandidatesArray_upstreamError() {
        assertKind(Kind.UPSTREAM_ERROR, "{\"candidates\":[]}");
    }

    // ─── UT-AI-05..07 (@ParameterizedTest) ───────────────────────────────────────

    @ParameterizedTest(name = "UT-AI-05..07: finishReason={0} → SAFETY_BLOCKED")
    @ValueSource(strings = {"PROHIBITED_CONTENT", "BLOCKLIST", "SPII"})
    @DisplayName("UT-AI-05..07: finishReason PROHIBITED_CONTENT / BLOCKLIST / SPII → SAFETY_BLOCKED")
    void blockingFinishReasons_safetyBlocked(String finishReason) {
        String raw = """
                {"candidates":[{"content":{"parts":[{"text":"x"}]},"finishReason":"%s"}]}
                """.formatted(finishReason);
        assertKind(Kind.SAFETY_BLOCKED, raw);
    }

    // ─── UT-AI-11 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-11: finishReason STOP nhưng không có part text nào → INVALID_JSON")
    void stopWithNoTextPart_invalidJson() {
        // parts rỗng → vòng lặp không tìm thấy text → ném INVALID_JSON
        String raw = """
                {"candidates":[{"content":{"parts":[]},"finishReason":"STOP"}]}
                """;
        assertKind(Kind.INVALID_JSON, raw);
    }
}
