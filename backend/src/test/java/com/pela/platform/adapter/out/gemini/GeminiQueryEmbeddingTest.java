package com.pela.platform.adapter.out.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.pela.shared.application.port.out.EmbeddingPort.TaskType;
import com.pela.shared.application.port.out.SettingsPort;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Lab 1 TC-RAG-15 (CO-4, SI-1.3): request embedding của truy vấn RAG gửi tới Gemini (máy chủ giả). */
class GeminiQueryEmbeddingTest {

    @Test
    @DisplayName("TC-RAG-15 gemini-embedding-001, RETRIEVAL_QUERY, 768 chiều")
    void queryUsesTheConfiguredModelTaskTypeAndDimensions() {
        Map<String, String> raw = Map.of("ai.model.embedding", "\"gemini-embedding-001\"",
                "ai.embedding.dimensions", "768", "ai.embedding_timeout_ms", "2000");
        SettingsPort settings = key -> Optional.ofNullable(raw.get(key));
        RestClient.Builder builder = RestClient.builder().baseUrl("https://gemini.test/v1beta");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String query = "Writing prompt. Topic: Travel. CEFR level: B1. Learner interests: food, music.";
        server.expect(requestTo("https://gemini.test/v1beta/models/gemini-embedding-001:embedContent"))
                .andExpect(jsonPath("$.content.parts[0].text").value(query))
                .andExpect(jsonPath("$.taskType").value("RETRIEVAL_QUERY"))
                .andExpect(jsonPath("$.outputDimensionality").value(768))
                .andRespond(withSuccess("{\"embedding\":{\"values\":["
                        + String.join(",", Collections.nCopies(768, "0.5")) + "]}}", MediaType.APPLICATION_JSON));

        float[] vector = new GeminiEmbeddingAdapter(builder.build(), settings).embed(query, TaskType.RETRIEVAL_QUERY);

        assertThat(vector).hasSize(768);
        server.verify();
    }
}
