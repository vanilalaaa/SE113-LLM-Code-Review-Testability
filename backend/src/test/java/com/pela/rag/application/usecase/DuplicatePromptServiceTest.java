package com.pela.rag.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pela.rag.application.port.in.FindDuplicateWritingPromptsUseCase.DuplicateWarning;
import com.pela.rag.application.port.in.FindDuplicateWritingPromptsUseCase.InFileDuplicate;
import com.pela.rag.application.port.in.FindDuplicateWritingPromptsUseCase.NewPrompt;
import com.pela.rag.application.port.in.SimilarWritingPrompt;
import com.pela.rag.application.port.out.WritingPromptVectorPort;
import com.pela.shared.application.port.out.EmbeddingPort;
import com.pela.shared.application.port.out.EmbeddingPort.TaskType;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.shared.application.usecase.AiRetry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit test thuần cho DuplicatePromptService — không Spring, không Testcontainers.
 *
 * <p><b>Lý do dùng ngưỡng 0.5 thay vì 0.95 (ngưỡng sản phẩm thực):</b>
 * 0.95 không biểu diễn chính xác trong IEEE-754 double (giá trị thực là ≈ 0.94999999999999995559).
 * Điều này làm cho phép so sánh {@code similarity >= threshold} không nhất quán khi tính toán
 * bằng float/double: vector "biên" được thiết kế để cosine = 0.95 toán học có thể ra 0.9499...
 * hoặc 0.9500...0001 tuỳ thứ tự phép tính, khiến test flaky. Ngưỡng 0.5 = 1/2 biểu diễn
 * chính xác trong nhị phân (0.1₂), bảo đảm vector biên {@code (1,0,0,0)·(1,1,1,1)} luôn cho
 * cosine = 1/2 = 0.5 chính xác tuyệt đối, và vector dưới biên {@code (1,0,0,0)·(1,1,1,1.1)}
 * luôn < 0.5. Độ chính xác này đủ để kiểm tra logic >=, không phụ thuộc lỗi làm tròn.
 */
class DuplicatePromptServiceTest {

    // ─── Settings stub ───────────────────────────────────────────────────────────
    // 0.5 = "0.5" JSON → đúng ngưỡng biểu diễn nhị phân; 0.95 không biểu diễn chính xác (xem comment lớp).

    private static final Map<String, String> SETTINGS = Map.of(
            DuplicatePromptService.THRESHOLD_SETTING, "0.5",
            DuplicatePromptService.MAX_RESULTS_SETTING, "5",
            DuplicatePromptService.MODEL_SETTING, "\"gemini-embedding-001\"",
            "ai.rate_limit.max_retries", "2");

    private final SettingsPort settings = key -> Optional.ofNullable(SETTINGS.get(key));

    // ─── Vectors ─────────────────────────────────────────────────────────────────

    /**
     * (1,0,0,0) với (1,1,1,1):
     *   cosine = 1 / (1 × √4) = 0.5  ← đúng bằng ngưỡng
     */
    private static final float[] V_A = {1f, 0f, 0f, 0f};
    private static final float[] V_B_AT   = {1f, 1f, 1f, 1f};    // cosine(A,B_AT)   = 0.5

    /**
     * (1,0,0,0) với (1,1,1,1.1):
     *   cosine = 1 / (1 × √4.21) ≈ 0.4874 ← dưới ngưỡng
     */
    private static final float[] V_B_BELOW = {1f, 1f, 1f, 1.1f}; // cosine(A,B_BELOW) ≈ 0.4874

    /**
     * Vectors 2D cho UT-RAG-06 (3 prompt với các cosine khác nhau).
     * p0=(1,0); p1=(0.6, 0.8) → cosine(p0,p1) = 0.6; p2=(0.9, 0.4359...) → cosine(p0,p2) = 0.9.
     * Tất cả đã có L2-norm = 1.
     */
    private static final float[] P0 = {1f, 0f};
    private static final float[] P1 = {0.6f, 0.8f};                              // cos(P0,P1) = 0.6
    private static final float[] P2 = {0.9f, (float) Math.sqrt(1 - 0.81)};       // cos(P0,P2) = 0.9

    // ─── Shared mocks ────────────────────────────────────────────────────────────

    private WritingPromptVectorPort vectorPort;
    private DuplicatePromptService service;

    @BeforeEach
    void setUp() {
        vectorPort = mock(WritingPromptVectorPort.class);
    }

    /** Tạo service với EmbeddingPort trả vector cố định theo text. */
    private DuplicatePromptService serviceWith(EmbeddingPort embedding) {
        return new DuplicatePromptService(vectorPort, embedding, settings,
                new AiRetry(settings, d -> { }, () -> Instant.EPOCH, () -> 0.0));
    }

    /** EmbeddingPort trả cùng một vector cho mọi text — đủ cho các test không cần phân biệt vector theo text. */
    private EmbeddingPort fixedVector(float[] v) {
        return (text, type) -> v;
    }

    // ─── UT-RAG-01 ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-RAG-01: danh sách rỗng → kết quả rỗng")
    void emptyInput_returnsEmpty() {
        service = serviceWith(fixedVector(V_A));

        List<DuplicateWarning> result = service.checkImport(List.of());

        assertThat(result).isEmpty();
        verify(vectorPort, never()).similarAtLeast(any(), eq(0.5), eq(5), isNull());
    }

    // ─── UT-RAG-02 ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-RAG-02: 1 prompt, port.similarAtLeast trả rỗng → rỗng; verify port gọi đúng (vector, 0.5, 5, null)")
    void singlePrompt_noSimilar_returnsEmpty() {
        service = serviceWith(fixedVector(V_A));
        when(vectorPort.similarAtLeast(any(), eq(0.5), eq(5), isNull())).thenReturn(List.of());

        List<DuplicateWarning> result = service.checkImport(
                List.of(new NewPrompt("Write about climate change.", "Environment", "B2")));

        assertThat(result).isEmpty();
        // verify port gọi đúng tham số (threshold=0.5, maxResults=5, excludeId=null)
        verify(vectorPort).similarAtLeast(V_A, 0.5, 5, null);
    }

    // ─── UT-RAG-03 ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-RAG-03: 1 prompt, port trả 1 match (topic khác, level khác) → 1 warning (index 0, existing=[match], inFile=[])")
    void singlePrompt_oneExistingMatch_returnsOneWarning() {
        UUID matchId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
        SimilarWritingPrompt match = new SimilarWritingPrompt(matchId, "Discuss global warming.", "Science", "C1", 0.8);

        service = serviceWith(fixedVector(V_A));
        when(vectorPort.similarAtLeast(any(), eq(0.5), eq(5), isNull())).thenReturn(List.of(match));

        List<DuplicateWarning> result = service.checkImport(
                List.of(new NewPrompt("Write about climate change.", "Environment", "B2")));

        assertThat(result).hasSize(1);
        DuplicateWarning w = result.get(0);
        assertThat(w.promptIndex()).isEqualTo(0);
        assertThat(w.existing()).containsExactly(match);
        assertThat(w.inFile()).isEmpty();
    }

    // ─── UT-RAG-04 ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-RAG-04: 2 prompt cosine đúng 0.5 (= ngưỡng) → 2 warning, prompt 0 inFile=[1] và ngược lại")
    void twoPromptsAtThreshold_bothWarn_crossReference() {
        // Cả 2 prompt nhận cùng vector V_A — cosine(V_A, V_A) = 1.0 >= 0.5
        // Nhưng để kiểm tra "đúng bằng biên" ta dùng 2 prompt khác vector: p0=V_A, p1=V_B_AT
        // cosine(V_A, V_B_AT) = 0.5 → đúng bằng ngưỡng
        service = serviceWith((text, type) -> text.startsWith("A") ? V_A : V_B_AT);
        when(vectorPort.similarAtLeast(any(), eq(0.5), eq(5), isNull())).thenReturn(List.of());

        NewPrompt pA = new NewPrompt("Alpha text", "Topic", "B1");
        NewPrompt pB = new NewPrompt("Beta text",  "Topic", "B1");

        List<DuplicateWarning> result = service.checkImport(List.of(pA, pB));

        assertThat(result).hasSize(2);

        DuplicateWarning w0 = result.stream().filter(w -> w.promptIndex() == 0).findFirst().orElseThrow();
        assertThat(w0.inFile()).hasSize(1);
        assertThat(w0.inFile().get(0).otherIndex()).isEqualTo(1);

        DuplicateWarning w1 = result.stream().filter(w -> w.promptIndex() == 1).findFirst().orElseThrow();
        assertThat(w1.inFile()).hasSize(1);
        assertThat(w1.inFile().get(0).otherIndex()).isEqualTo(0);
    }

    // ─── UT-RAG-05 ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-RAG-05: 2 prompt cosine ≈ 0.4874 (dưới ngưỡng) → rỗng")
    void twoPromptsJustBelowThreshold_noWarning() {
        // cosine(V_A, V_B_BELOW) = 1/√4.21 ≈ 0.4874 < 0.5
        service = serviceWith((text, type) -> text.startsWith("A") ? V_A : V_B_BELOW);
        when(vectorPort.similarAtLeast(any(), eq(0.5), eq(5), isNull())).thenReturn(List.of());

        NewPrompt pA = new NewPrompt("Alpha text", "Topic", "B1");
        NewPrompt pB = new NewPrompt("Beta text",  "Topic", "B1");

        List<DuplicateWarning> result = service.checkImport(List.of(pA, pB));

        assertThat(result).isEmpty();
    }

    // ─── UT-RAG-06 ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-RAG-06: 3 prompt, cos(p0,p1)=0.6, cos(p0,p2)=0.9 → inFile của p0 = [p2(0.9), p1(0.6)] (giảm dần)")
    void threePrompts_inFileSortedBySimilarityDescending() {
        // P0=(1,0), P1=(0.6,0.8) cos=0.6, P2=(0.9,√0.19) cos=0.9
        // cos(P1,P2) = 0.6*0.9 + 0.8*√0.19 ≈ 0.54 + 0.349 = 0.889 ≥ 0.5 → p1 cũng warn
        service = serviceWith((text, type) -> switch (text) {
            case "p0" -> P0;
            case "p1" -> P1;
            default   -> P2;
        });
        when(vectorPort.similarAtLeast(any(), eq(0.5), eq(5), isNull())).thenReturn(List.of());

        NewPrompt np0 = new NewPrompt("p0", "T", "B1");
        NewPrompt np1 = new NewPrompt("p1", "T", "B2");
        NewPrompt np2 = new NewPrompt("p2", "T", "C1");

        List<DuplicateWarning> result = service.checkImport(List.of(np0, np1, np2));

        // Tìm warning của p0
        DuplicateWarning w0 = result.stream()
                .filter(w -> w.promptIndex() == 0)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No warning for p0"));

        List<InFileDuplicate> inFile = w0.inFile();
        assertThat(inFile).hasSize(2);
        // Thứ tự giảm dần theo similarity
        assertThat(inFile.get(0).otherIndex()).isEqualTo(2); // p2, similarity ≈ 0.9
        assertThat(inFile.get(0).similarity()).isGreaterThan(inFile.get(1).similarity());
        assertThat(inFile.get(1).otherIndex()).isEqualTo(1); // p1, similarity = 0.6
    }
}
