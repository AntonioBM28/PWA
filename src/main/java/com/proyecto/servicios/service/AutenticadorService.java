package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.onboarding.Autenticador;
import com.proyecto.servicios.entity.onboarding.Usuario;
import com.proyecto.servicios.exception.CodigoVerificacionException;
import com.proyecto.servicios.repositorys.onboarding.AutenticadorRepository;
import com.proyecto.servicios.security.CifradorSecretos;
import com.proyecto.servicios.security.Totp;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Google Authenticator de cada usuario: genera el secreto para vincularlo (codigo QR) y valida
 * los codigos de 6 digitos del inicio de sesion y de las compras.
 */
@Service
@Slf4j
public class AutenticadorService {

    static final String MENSAJE_INCORRECTO = "El codigo de Google Authenticator es incorrecto";
    static final String MENSAJE_REPETIDO = "Ese codigo ya se uso; espera a que Google Authenticator muestre el siguiente";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AutenticadorRepository repository;
    private final CifradorSecretos cifrador;
    private final Clock reloj;
    private final String emisor;

    public AutenticadorService(AutenticadorRepository repository, CifradorSecretos cifrador, Clock reloj,
                               @Value("${onboarding.autenticador.emisor:PagosApp}") String emisor) {
        this.repository = repository;
        this.cifrador = cifrador;
        this.reloj = reloj;
        this.emisor = emisor;
    }

    /** Datos para vincular Google Authenticator: el QR (otpauth://) y la clave para capturarla a mano. */
    public record Vinculacion(String otpauthUri, String claveManual) {
    }

    /**
     * Si el usuario todavia no activa Google Authenticator, devuelve los datos para vincularlo
     * (reutiliza el secreto pendiente, asi el QR no cambia entre intentos). Si ya lo activo, vacio.
     */
    @Transactional
    public Optional<Vinculacion> vinculacionPendiente(Usuario usuario) {
        Autenticador autenticador = repository.findById(usuario.getId()).orElseGet(() -> nuevo(usuario.getId()));
        if (autenticador.isActivo()) {
            return Optional.empty();
        }
        String clave = Totp.base32(cifrador.descifrar(autenticador.getSecretoCifrado()));
        return Optional.of(new Vinculacion(Totp.uri(emisor, usuario.getCorreo(), clave), agrupar(clave)));
    }

    private Autenticador nuevo(Integer usuarioId) {
        Autenticador autenticador = new Autenticador();
        autenticador.setUsuarioId(usuarioId);
        autenticador.setSecretoCifrado(cifrador.cifrar(Totp.nuevoSecreto(RANDOM)));
        autenticador.setFechaCreacion(OffsetDateTime.now(reloj));
        return repository.save(autenticador);
    }

    /**
     * Valida un codigo de 6 digitos. El primer codigo correcto activa el autenticador. Un codigo
     * (periodo de 30 s) no se acepta dos veces.
     *
     * @throws CodigoVerificacionException si el codigo es incorrecto, repetido o no hay autenticador
     */
    @Transactional(noRollbackFor = CodigoVerificacionException.class)
    public void verificar(Integer usuarioId, String codigo) {
        Autenticador autenticador = repository.bloquear(usuarioId)
                .orElseThrow(() -> new CodigoVerificacionException(
                        "Primero vincula Google Authenticator; inicia sesion de nuevo", HttpStatus.CONFLICT));
        byte[] secreto = cifrador.descifrar(autenticador.getSecretoCifrado());
        OptionalLong paso = Totp.verificar(secreto, codigo, reloj.instant());
        if (paso.isEmpty()) {
            throw new CodigoVerificacionException(MENSAJE_INCORRECTO, HttpStatus.BAD_REQUEST);
        }
        if (autenticador.getUltimoPaso() != null && paso.getAsLong() <= autenticador.getUltimoPaso()) {
            throw new CodigoVerificacionException(MENSAJE_REPETIDO, HttpStatus.BAD_REQUEST);
        }
        autenticador.setUltimoPaso(paso.getAsLong());
        if (!autenticador.isActivo()) {
            autenticador.setActivo(true);
            autenticador.setFechaActivacion(OffsetDateTime.now(reloj));
            log.info("Google Authenticator activado: usuario id={}", usuarioId);
        }
    }

    /** ABCD EFGH IJKL ...: mas facil de capturar a mano. */
    static String agrupar(String clave) {
        return clave.replaceAll("(.{4})(?!$)", "$1 ");
    }
}
