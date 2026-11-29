package com.proyecto.servicios.model.onboarding;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.proyecto.servicios.model.GenericResponse;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Primer paso del inicio de sesion: la contrasena fue correcta. Todavia no hay sesion; la app debe
 * enviar el codigo de Google Authenticator junto con desafioId. Si el usuario aun no lo vincula,
 * incluye el codigo QR (otpauthUri) y la clave para capturarla a mano.
 */
@Getter
@Setter
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DesafioVerificacionResponse extends GenericResponse {
    private UUID desafioId;
    /** Segundos que tiene el usuario para escribir el codigo. */
    private long expiraEnSegundos;
    /** true si primero debe vincular Google Authenticator (escanear el QR). */
    private boolean requiereVinculacion;
    /** Contenido del codigo QR (otpauth://totp/...). Solo al vincular. */
    private String otpauthUri;
    /** Clave en Base32 para capturarla a mano en Google Authenticator. Solo al vincular. */
    private String claveManual;
}
