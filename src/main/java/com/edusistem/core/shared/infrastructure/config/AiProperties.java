package com.edusistem.core.shared.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Asistente de IA (Claude). Apagado por defecto: sin {@code enabled=true} y una API key, las funciones que lo usan
 * responden AI_NOT_CONFIGURED (las observaciones siguen disponibles con plantillas, sin IA).
 */
@ConfigurationProperties(prefix = "edusistem.ai")
public record AiProperties(boolean enabled, String apiKey, String model, Duration timeout, String baseUrl) {

    public AiProperties {
        model = model == null || model.isBlank() ? "claude-opus-5-5" : model;
        timeout = timeout == null ? Duration.ofSeconds(90) : timeout;
    }

    public boolean configured() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }
}
