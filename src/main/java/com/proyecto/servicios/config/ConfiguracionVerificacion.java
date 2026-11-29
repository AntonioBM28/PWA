package com.proyecto.servicios.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Reglas del segundo factor del inicio de sesion (onboarding.verificacion.* en application.properties).
 *
 * @param vigencia    tiempo para escribir el codigo de Google Authenticator
 * @param maxIntentos codigos incorrectos permitidos por desafio antes de invalidarlo
 */
@ConfigurationProperties(prefix = "onboarding.verificacion")
public record ConfiguracionVerificacion(Duration vigencia, int maxIntentos) {
}
