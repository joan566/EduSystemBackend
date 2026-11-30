package com.edusistem.core.shared.domain.exceptions;

/** Un servicio externo necesario (p. ej. el de IA) no respondió o no está configurado; se responde 503. */
public class ServiceUnavailableException extends DomainException {

    public ServiceUnavailableException(String code, String message) {
        super(code, message);
    }
}
