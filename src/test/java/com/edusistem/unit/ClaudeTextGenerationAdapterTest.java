package com.edusistem.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edusistem.core.shared.domain.exceptions.ServiceUnavailableException;
import com.edusistem.core.shared.domain.outputports.TextGenerationPort;
import com.edusistem.core.shared.infrastructure.adapter.ClaudeTextGenerationAdapter;
import com.edusistem.core.shared.infrastructure.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** El adaptador de Claude contra un servidor HTTP local que imita la API de mensajes. */
class ClaudeTextGenerationAdapterTest {

    public record Answer(String observation, List<String> tags) {
    }

    private final ObjectMapper json = new ObjectMapper();
    private HttpServer server;
    private final AtomicReference<JsonNode> lastBody = new AtomicReference<>();
    private final AtomicReference<String> lastBeta = new AtomicReference<>();
    private final AtomicReference<String> lastKey = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String response;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            lastBody.set(json.readTree(exchange.getRequestBody()));
            lastBeta.set(exchange.getRequestHeaders().getFirst("anthropic-beta"));
            lastKey.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ClaudeTextGenerationAdapter adapter(boolean enabled) {
        return new ClaudeTextGenerationAdapter(new AiProperties(enabled, "test-key", null, Duration.ofSeconds(5),
                "http://127.0.0.1:" + server.getAddress().getPort()));
    }

    private static String message(String text, String stopReason) {
        return """
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[{"type":"text","text":%s}],"stop_reason":"%s","stop_sequence":null,
                 "usage":{"input_tokens":10,"output_tokens":5}}""".formatted(quote(text), stopReason);
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    @Test
    void sendsStructuredRequestWithFallbacksAndParsesTheTypedAnswer() {
        response = message("{\"observation\":\"[NOMBRE] avanzó mucho.\",\"tags\":[\"a\",\"b\"]}", "end_turn");
        Answer answer = adapter(true).generate(new TextGenerationPort.Request("sistema", "datos", 1000), Answer.class);

        assertThat(answer.observation()).isEqualTo("[NOMBRE] avanzó mucho.");
        assertThat(answer.tags()).containsExactly("a", "b");
        JsonNode body = lastBody.get();
        assertThat(body.get("model").asText()).isEqualTo("claude-opus-5-5");
        assertThat(body.get("max_tokens").asInt()).isEqualTo(1000);
        assertThat(body.get("fallbacks").asText()).isEqualTo("default");
        assertThat(body.get("output_config").get("format").get("type").asText()).isEqualTo("json_schema");
        assertThat(body.get("messages").get(0).get("content").toString()).contains("datos");
        assertThat(body.toString()).contains("sistema");
        assertThat(lastBeta.get()).contains("server-side-fallback-2026-07-01");
        assertThat(lastKey.get()).isEqualTo("Bearer test-key");
    }

    @Test
    void mapsRefusalsErrorsAndMissingConfiguration() {
        response = message("", "refusal");
        assertThatThrownBy(() -> adapter(true).generate(new TextGenerationPort.Request("s", "u", 100), Answer.class))
                .isInstanceOf(ServiceUnavailableException.class).hasFieldOrPropertyWithValue("code", "AI_DECLINED");

        status = 400;
        response = "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"bad\"}}";
        assertThatThrownBy(() -> adapter(true).generate(new TextGenerationPort.Request("s", "u", 100), Answer.class))
                .isInstanceOf(ServiceUnavailableException.class).hasFieldOrPropertyWithValue("code", "AI_UNAVAILABLE");

        assertThat(adapter(false).isAvailable()).isFalse();
        assertThatThrownBy(() -> adapter(false).generate(new TextGenerationPort.Request("s", "u", 100), Answer.class))
                .isInstanceOf(ServiceUnavailableException.class).hasFieldOrPropertyWithValue("code", "AI_NOT_CONFIGURED");
    }
}
