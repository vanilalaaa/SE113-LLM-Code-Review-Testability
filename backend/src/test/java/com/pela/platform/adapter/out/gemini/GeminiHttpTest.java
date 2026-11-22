package com.pela.platform.adapter.out.gemini;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.shared.application.port.out.AiCallException;
import com.pela.shared.application.port.out.AiCallException.Kind;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Unit test thuần cho {@link GeminiHttp#translate(String, Throwable)}.
 * Gọi trực tiếp static method — không cần Spring context, không cần MockRestServiceServer.
 *
 * <p>Dựng {@link RestClientResponseException} qua subclass có static {@code create()}:
 * {@link HttpClientErrorException#create} cho 4xx, {@link HttpServerErrorException#create} cho 5xx.
 */
class GeminiHttpTest {

    private static final String OP = "generateContent";

    // ─── helpers ─────────────────────────────────────────────────────────────────

    /** 4xx — dùng HttpClientErrorException.create(statusCode, reason, headers, body, charset). */
    private static RestClientResponseException http4xx(HttpStatus status) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(),
                HttpHeaders.EMPTY, new byte[0], null);
    }

    /** 5xx — dùng HttpServerErrorException.create(statusCode, reason, headers, body, charset). */
    private static RestClientResponseException http5xx(HttpStatus status) {
        return HttpServerErrorException.create(status, status.getReasonPhrase(),
                HttpHeaders.EMPTY, new byte[0], null);
    }

    private AiCallException translate(Throwable cause) {
        return GeminiHttp.translate(OP, cause);
    }

    private void assertKind(Kind expected, Throwable cause) {
        assertThat(translate(cause).kind()).isEqualTo(expected);
    }

    // ─── UT-AI-12 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-12: AiCallException → trả lại chính instance đó (identity)")
    void aiCallExceptionPassthrough_sameInstance() {
        AiCallException original = new AiCallException(Kind.RATE_LIMITED, "already translated");

        AiCallException result = translate(original);

        assertThat(result).isSameAs(original);
    }

    // ─── UT-AI-14 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-14: HTTP 408 → TIMEOUT")
    void http408_timeout() {
        assertKind(Kind.TIMEOUT, http4xx(HttpStatus.REQUEST_TIMEOUT));
    }

    // ─── UT-AI-15 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-15: HTTP 504 → TIMEOUT")
    void http504_timeout() {
        assertKind(Kind.TIMEOUT, http5xx(HttpStatus.GATEWAY_TIMEOUT));
    }

    // ─── UT-AI-17 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-17: HTTP 400 → UPSTREAM_ERROR; cause là RestClientResponseException với status 400")
    void http400_upstreamError_causeCarriesStatus() {
        // GeminiHttp.failure() với non-tts operation không embed "HTTP 400" in AiCallException.message;
        // "HTTP 400" đi vào detail (log) và getCause() — assert cả kind và cause.
        RestClientResponseException http400 = http4xx(HttpStatus.BAD_REQUEST);

        AiCallException ex = translate(http400);

        assertThat(ex.kind()).isEqualTo(Kind.UPSTREAM_ERROR);
        // cause phải là chính RestClientResponseException (HTTP 400)
        assertThat(ex.getCause()).isSameAs(http400);
        assertThat(ex.getCause().getMessage()).contains("400");
    }

    // ─── UT-AI-19 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-19: ResourceAccessException bọc HttpTimeoutException → TIMEOUT")
    void resourceAccessWrappingHttpTimeoutException_timeout() {
        HttpTimeoutException httpTimeout = new HttpTimeoutException("HTTP timeout");
        ResourceAccessException rae = new ResourceAccessException("I/O error", httpTimeout);

        assertKind(Kind.TIMEOUT, rae);
    }

    // ─── UT-AI-20 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-20: ResourceAccessException bọc ConnectException → UPSTREAM_ERROR")
    void resourceAccessWrappingConnectException_upstreamError() {
        ConnectException ce = new ConnectException("Connection refused");
        ResourceAccessException rae = new ResourceAccessException("I/O error", ce);

        assertKind(Kind.UPSTREAM_ERROR, rae);
    }

    // ─── UT-AI-21 ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AI-21: IllegalStateException → UPSTREAM_ERROR")
    void illegalStateException_upstreamError() {
        assertKind(Kind.UPSTREAM_ERROR, new IllegalStateException("unexpected state"));
    }
}
