package com.proyecto.servicios.service.transaccion;

import com.proyecto.servicios.entity.onboarding.AutorizacionTransaccion;
import com.proyecto.servicios.exception.CodigoVerificacionException;
import com.proyecto.servicios.exception.NipException;
import com.proyecto.servicios.model.transaccion.AutorizacionTransaccionRequest;
import com.proyecto.servicios.model.transaccion.AutorizacionTransaccionResponse;
import com.proyecto.servicios.model.transaccion.CrearTransaccionRequest;
import com.proyecto.servicios.repositorys.onboarding.AutorizacionTransaccionRepository;
import com.proyecto.servicios.service.AutenticadorService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Autorizacion de las compras, como en la banca: (1) el cliente confirma la operacion con su NIP y
 * se crea una autorizacion ligada a esos datos (cuenta, producto, destino, referencia y monto);
 * (2) la compra se ejecuta con el codigo de Google Authenticator del cliente. La autorizacion vence
 * en pocos minutos, sirve una sola vez y admite pocos intentos.
 */
@Service
@Slf4j
public class AutorizacionTransaccionService {

    static final int MAX_INTENTOS = 3;
    static final String MENSAJE_AUTORIZADA = "NIP correcto; confirma con el codigo de Google Authenticator";

    private final AutorizacionTransaccionRepository repository;
    private final NipService nipService;
    private final TransaccionService transaccionService;
    private final AutenticadorService autenticadorService;
    private final Clock reloj;
    private final Duration vigencia;

    public AutorizacionTransaccionService(AutorizacionTransaccionRepository repository,
                                          NipService nipService,
                                          TransaccionService transaccionService,
                                          AutenticadorService autenticadorService,
                                          Clock reloj,
                                          @Value("${onboarding.autorizacion-compra.vigencia:3m}") Duration vigencia) {
        this.repository = repository;
        this.nipService = nipService;
        this.transaccionService = transaccionService;
        this.autenticadorService = autenticadorService;
        this.reloj = reloj;
        this.vigencia = vigencia;
    }

    /** Paso 1: valida la compra y el NIP y crea la autorizacion para esa operacion. */
    @Transactional(noRollbackFor = NipException.class)
    public AutorizacionTransaccionResponse autorizar(AutorizacionTransaccionRequest request, JwtAuthenticationToken auth) {
        Integer usuarioId = usuarioId(auth);
        // Primero los datos de la compra: no se gasta un intento de NIP en una operacion invalida
        transaccionService.validarCompra(request);
        nipService.verificar(usuarioId, request.getNip());

        OffsetDateTime ahora = OffsetDateTime.now(reloj);
        AutorizacionTransaccion autorizacion = new AutorizacionTransaccion();
        autorizacion.setId(UUID.randomUUID());
        autorizacion.setUsuarioId(usuarioId);
        autorizacion.setHuellaSolicitud(transaccionService.huella(request.getNumeroCuenta(), request));
        autorizacion.setFechaCreacion(ahora);
        autorizacion.setFechaExpiracion(ahora.plus(vigencia));
        repository.save(autorizacion);
        log.info("Compra autorizada con NIP: usuario id={}", usuarioId);

        AutorizacionTransaccionResponse response = new AutorizacionTransaccionResponse();
        response.setCodigo(0);
        response.setMensaje(MENSAJE_AUTORIZADA);
        response.setAutorizacionId(autorizacion.getId());
        response.setVigenciaSegundos(vigencia.toSeconds());
        response.setExpiraEn(autorizacion.getFechaExpiracion());
        return response;
    }

    /**
     * Paso 2: valida la autorizacion y el codigo de Google Authenticator antes de ejecutar la compra.
     * Reintentar la misma compra con la misma Idempotency-Key no vuelve a pedir el codigo.
     */
    @Transactional(noRollbackFor = NipException.class)
    public void consumir(CrearTransaccionRequest request, String idempotencyKey, JwtAuthenticationToken auth) {
        Integer usuarioId = usuarioId(auth);
        AutorizacionTransaccion autorizacion = repository.bloquear(request.getAutorizacionId())
                .filter(a -> a.getUsuarioId().equals(usuarioId))
                .orElseThrow(() -> new NipException("La autorizacion no es valida; confirma de nuevo con tu NIP",
                        HttpStatus.GONE));
        if (autorizacion.getFechaUso() != null) {
            if (idempotencyKey != null && idempotencyKey.equals(autorizacion.getClaveIdempotencia())) {
                return;
            }
            throw new NipException("Esta autorizacion ya se utilizo; confirma de nuevo con tu NIP", HttpStatus.GONE);
        }
        if (autorizacion.getIntentosFallidos() >= MAX_INTENTOS) {
            throw new NipException("Superaste los intentos del codigo; confirma de nuevo con tu NIP", HttpStatus.GONE);
        }
        if (!autorizacion.getFechaExpiracion().isAfter(OffsetDateTime.now(reloj))) {
            throw new NipException("El tiempo para confirmar termino; confirma de nuevo con tu NIP", HttpStatus.GONE);
        }
        if (!autorizacion.getHuellaSolicitud().equals(transaccionService.huella(request.getNumeroCuenta(), request))) {
            throw new NipException("Los datos de la operacion cambiaron; confirma de nuevo con tu NIP",
                    HttpStatus.CONFLICT);
        }
        try {
            autenticadorService.verificar(usuarioId, request.getCodigoAutenticador());
        } catch (CodigoVerificacionException e) {
            if (e.getHttpStatus() != HttpStatus.BAD_REQUEST) {
                throw new NipException(e.getMessage(), e.getHttpStatus());
            }
            int intentos = autorizacion.getIntentosFallidos() + 1;
            autorizacion.setIntentosFallidos((short) intentos);
            int restantes = MAX_INTENTOS - intentos;
            throw restantes > 0
                    ? new NipException(e.getMessage() + ". Te quedan " + restantes
                    + (restantes == 1 ? " intento" : " intentos"), HttpStatus.BAD_REQUEST)
                    : new NipException("Superaste los intentos del codigo; confirma de nuevo con tu NIP",
                    HttpStatus.GONE);
        }
        autorizacion.setFechaUso(OffsetDateTime.now(reloj));
        autorizacion.setClaveIdempotencia(idempotencyKey);
    }

    static Integer usuarioId(JwtAuthenticationToken auth) {
        try {
            return Integer.valueOf(auth.getToken().getSubject());
        } catch (NumberFormatException | NullPointerException e) {
            throw new NipException("Sesion invalida", HttpStatus.UNAUTHORIZED);
        }
    }
}
