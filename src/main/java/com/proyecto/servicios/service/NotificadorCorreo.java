package com.proyecto.servicios.service;

/**
 * Envio de correos. Hay dos implementaciones segun onboarding.correo.proveedor: smtp (Gmail, en
 * desarrollo) y brevo (API HTTPS, en Render, donde el SMTP esta bloqueado).
 */
public interface NotificadorCorreo {

    /**
     * Envia un correo con version en texto plano y en HTML.
     *
     * @throws com.proyecto.servicios.exception.CorreoNoEnviadoException si el proveedor falla
     */
    void enviar(String para, String asunto, String texto, String html);
}
