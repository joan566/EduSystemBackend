package com.edusistem.core.shared.infrastructure.adapter;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.edusistem.core.shared.domain.exceptions.ServiceUnavailableException;
import com.edusistem.core.shared.domain.outputports.TextGenerationPort;
import com.edusistem.core.shared.infrastructure.config.AiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * {@link TextGenerationPort} con la API de Claude y salidas estructuradas (el SDK deriva el JSON Schema del record
 * pedido y valida la respuesta). Activa el reintento en otro modelo del lado del servidor ({@code fallbacks:
 * "default"}) por si el modelo declina una petición legítima.
 */
@Component
public class ClaudeTextGenerationAdapter implements TextGenerationPort {

    private static final Logger log = LoggerFactory.getLogger(ClaudeTextGenerationAdapter.class);
    private static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private final AiProperties properties;
    private volatile AnthropicClient client;

    public ClaudeTextGenerationAdapter(AiProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean isAvailable() {
        return properties.configured();
    }

    @Override
    public <T> T generate(Request request, Class<T> responseType) {
        if (!isAvailable()) {
            throw new ServiceUnavailableException("AI_NOT_CONFIGURED",
                    "The AI assistant is not configured on this server");
        }
        StructuredMessageCreateParams<T> params = MessageCreateParams.builder()
                .model(properties.model())
                .maxTokens(request.maxTokens())
                .system(request.system())
                .addUserMessage(request.user())
                .outputConfig(responseType)
                .putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                .build();
        StructuredMessage<T> response;
        try {
            response = client().messages().create(params);
        } catch (RateLimitException e) {
            throw new ServiceUnavailableException("AI_BUSY", "The AI assistant is busy; try again in a moment");
        } catch (AnthropicServiceException e) {
            log.warn("AI request failed with status {}", e.statusCode());
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant could not answer; try again later");
        } catch (AnthropicException e) {
            log.warn("AI request failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant could not answer; try again later");
        }
        if (response.stopReason().filter(StopReason.REFUSAL::equals).isPresent()) {
            throw new ServiceUnavailableException("AI_DECLINED", "The AI assistant declined this request");
        }
        if (response.stopReason().filter(StopReason.MAX_TOKENS::equals).isPresent()) {
            throw new ServiceUnavailableException("AI_INCOMPLETE", "The AI answer was too long; ask for less content");
        }
        return response.content().stream().flatMap(block -> block.text().stream())
                .map(text -> text.text()).findFirst()
                .orElseThrow(() -> new ServiceUnavailableException("AI_UNAVAILABLE",
                        "The AI assistant returned an empty answer"));
    }

    private AnthropicClient client() {
        AnthropicClient current = client;
        if (current == null) {
            synchronized (this) {
                if (client == null) {
                    AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                            .apiKey(properties.apiKey()).timeout(properties.timeout()).maxRetries(2);
                    if (properties.baseUrl() != null && !properties.baseUrl().isBlank()) {
                        builder.baseUrl(properties.baseUrl());
                    }
                    client = builder.build();
                }
                current = client;
            }
        }
        return current;
    }
}
