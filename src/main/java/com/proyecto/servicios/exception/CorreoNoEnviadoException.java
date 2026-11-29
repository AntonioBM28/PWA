package com.proyecto.servicios.exception;

import org.springframework.http.HttpStatus;

/** El proveedor de correo no acepto el mensaje. */
public class CorreoNoEnviadoException extends OnboardingException {

    public CorreoNoEnviadoException() {
        super("No fue posible enviar el correo; intenta de nuevo en unos minutos", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
