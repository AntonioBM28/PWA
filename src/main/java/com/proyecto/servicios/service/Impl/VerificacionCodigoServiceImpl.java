package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.config.ConfiguracionVerificacion;
import com.proyecto.servicios.entity.onboarding.CodigoVerificacion;
import com.proyecto.servicios.entity.onboarding.Usuario;
import com.proyecto.servicios.enums.Plataforma;
import com.proyecto.servicios.exception.CodigoVerificacionException;
import com.proyecto.servicios.model.onboarding.DesafioVerificacionResponse;
import com.proyecto.servicios.repositorys.onboarding.CodigoVerificacionRepository;
import com.proyecto.servicios.service.AutenticadorService;
import com.proyecto.servicios.service.VerificacionCodigoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Desafio del inicio de sesion con Google Authenticator: vence en pocos minutos, se puede usar una
 * sola vez y admite pocos intentos. El codigo lo valida {@link AutenticadorService}.
 */
@Service
@Slf4j
public class VerificacionCodigoServiceImpl implements VerificacionCodigoService {

    static final int CODIGO_EXITO = 0;
    static final String MENSAJE_CODIGO = "Escribe el codigo de Google Authenticator";
    static final String MENSAJE_VINCULAR = "Vincula Google Authenticator y escribe el codigo que te muestre";
    static final String MENSAJE_NO_VALIDO = "La verificacion ya no es valida; inicia sesion de nuevo";
    static final String MENSAJE_SIN_INTENTOS = "Superaste los intentos permitidos; inicia sesion de nuevo";

    private final CodigoVerificacionRepository codigoRepository;
    private final AutenticadorService autenticadorService;
    private final ConfiguracionVerificacion config;
    private final Clock reloj;

    public VerificacionCodigoServiceImpl(CodigoVerificacionRepository codigoRepository,
                                         AutenticadorService autenticadorService,
                                         ConfiguracionVerificacion config,
                                         Clock reloj) {
        this.codigoRepository = codigoRepository;
        this.autenticadorService = autenticadorService;
        this.config = config;
        this.reloj = reloj;
    }

    @Override
    @Transactional
    public DesafioVerificacionResponse crearDesafio(Usuario usuario, Plataforma plataforma, String dispositivo,
                                                    boolean cerrarSesionAnterior) {
        OffsetDateTime ahora = OffsetDateTime.now(reloj);
        CodigoVerificacion desafio = new CodigoVerificacion();
        desafio.setId(UUID.randomUUID());
        desafio.setUsuarioId(usuario.getId());
        desafio.setPlataforma(plataforma);
        desafio.setDispositivo(dispositivo);
        desafio.setCerrarSesionAnterior(cerrarSesionAnterior);
        desafio.setFechaCreacion(ahora);
        desafio.setFechaEnvio(ahora);
        desafio.setFechaExpiracion(ahora.plus(config.vigencia()));
        codigoRepository.save(desafio);

        DesafioVerificacionResponse response = new DesafioVerificacionResponse();
        response.setCodigo(CODIGO_EXITO);
        response.setDesafioId(desafio.getId());
        response.setExpiraEnSegundos(Duration.between(ahora, desafio.getFechaExpiracion()).toSeconds());
        autenticadorService.vinculacionPendiente(usuario).ifPresentOrElse(vinculacion -> {
            response.setMensaje(MENSAJE_VINCULAR);
            response.setRequiereVinculacion(true);
            response.setOtpauthUri(vinculacion.otpauthUri());
            response.setClaveManual(vinculacion.claveManual());
        }, () -> response.setMensaje(MENSAJE_CODIGO));
        log.info("Desafio de inicio de sesion creado: usuario id={}, vincular={}", usuario.getId(),
                response.isRequiereVinculacion());
        return response;
    }

    @Override
    @Transactional(noRollbackFor = CodigoVerificacionException.class)
    public CodigoVerificacion validar(UUID desafioId, String codigo) {
        OffsetDateTime ahora = OffsetDateTime.now(reloj);
        CodigoVerificacion desafio = codigoRepository.bloquear(desafioId)
                .orElseThrow(() -> new CodigoVerificacionException(MENSAJE_NO_VALIDO, HttpStatus.GONE));

        if (desafio.getFechaUso() != null) {
            throw new CodigoVerificacionException("Esta verificacion ya se utilizo; inicia sesion de nuevo",
                    HttpStatus.GONE);
        }
        if (desafio.getIntentosFallidos() >= config.maxIntentos()) {
            throw new CodigoVerificacionException(MENSAJE_SIN_INTENTOS, HttpStatus.TOO_MANY_REQUESTS);
        }
        if (!desafio.getFechaExpiracion().isAfter(ahora)) {
            throw new CodigoVerificacionException("El tiempo para escribir el codigo termino; inicia sesion de nuevo",
                    HttpStatus.GONE);
        }
        try {
            autenticadorService.verificar(desafio.getUsuarioId(), codigo);
        } catch (CodigoVerificacionException e) {
            if (e.getHttpStatus() != HttpStatus.BAD_REQUEST) {
                throw e;
            }
            int intentos = desafio.getIntentosFallidos() + 1;
            desafio.setIntentosFallidos((short) intentos);
            log.warn("Codigo de Google Authenticator incorrecto: usuario id={}, intento={}",
                    desafio.getUsuarioId(), intentos);
            int restantes = config.maxIntentos() - intentos;
            throw restantes > 0
                    ? new CodigoVerificacionException(e.getMessage() + ". Te quedan " + restantes
                    + (restantes == 1 ? " intento" : " intentos"), HttpStatus.BAD_REQUEST)
                    : new CodigoVerificacionException(MENSAJE_SIN_INTENTOS, HttpStatus.TOO_MANY_REQUESTS);
        }
        desafio.setFechaUso(ahora);
        return desafio;
    }
}
