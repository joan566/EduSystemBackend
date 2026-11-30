package com.edusistem.core.shared.domain.outputports;

/**
 * Generación de texto con un modelo de lenguaje (borradores para el docente: observaciones, preguntas, rúbricas).
 * El docente siempre revisa y decide; nada generado se guarda sin su acción. Las peticiones no deben llevar datos
 * que identifiquen a un estudiante (nombres, códigos, documentos).
 */
public interface TextGenerationPort {

    /** Hay un proveedor configurado y habilitado. */
    boolean isAvailable();

    /**
     * Respuesta estructurada: el modelo devuelve un objeto del tipo pedido (un record con campos simples y listas).
     *
     * @throws com.edusistem.core.shared.domain.exceptions.ServiceUnavailableException si no está disponible, falla o
     *         declina la petición
     */
    <T> T generate(Request request, Class<T> responseType);

    /** {@code system}: instrucciones fijas de la tarea; {@code user}: los datos de esta petición. */
    record Request(String system, String user, long maxTokens) {
    }
}
