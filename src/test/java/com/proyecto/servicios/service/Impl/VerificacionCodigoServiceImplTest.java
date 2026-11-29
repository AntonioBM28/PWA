package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.config.ConfiguracionVerificacion;
import com.proyecto.servicios.entity.onboarding.CodigoVerificacion;
import com.proyecto.servicios.entity.onboarding.Usuario;
import com.proyecto.servicios.enums.Plataforma;
import com.proyecto.servicios.exception.CodigoVerificacionException;
import com.proyecto.servicios.model.onboarding.DesafioVerificacionResponse;
import com.proyecto.servicios.repositorys.onboarding.CodigoVerificacionRepository;
import com.proyecto.servicios.service.AutenticadorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VerificacionCodigoServiceImplTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T18:00:00Z");

    @Mock
    private CodigoVerificacionRepository codigoRepository;
    @Mock
    private AutenticadorService autenticadorService;

    private VerificacionCodigoServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new VerificacionCodigoServiceImpl(codigoRepository, autenticadorService,
                new ConfiguracionVerificacion(Duration.ofMinutes(5), 3), Clock.fixed(AHORA, ZoneOffset.UTC));
    }

    private static Usuario usuario() {
        Usuario u = new Usuario();
        u.setId(5);
        u.setCorreo("jose@mail.com");
        return u;
    }

    private static CodigoVerificacion desafio() {
        CodigoVerificacion d = new CodigoVerificacion();
        d.setId(UUID.randomUUID());
        d.setUsuarioId(5);
        d.setFechaExpiracion(OffsetDateTime.ofInstant(AHORA, ZoneOffset.UTC).plusMinutes(5));
        return d;
    }

    @Test
    void crearDesafio_conAutenticadorActivo_soloPideElCodigo() {
        when(autenticadorService.vinculacionPendiente(any())).thenReturn(Optional.empty());

        DesafioVerificacionResponse r = service.crearDesafio(usuario(), Plataforma.MOVIL, "disp", true);

        ArgumentCaptor<CodigoVerificacion> guardado = ArgumentCaptor.forClass(CodigoVerificacion.class);
        verify(codigoRepository).save(guardado.capture());
        assertNull(guardado.getValue().getCodigoHash());
        assertTrue(guardado.getValue().isCerrarSesionAnterior());
        assertEquals(300, r.getExpiraEnSegundos());
        assertFalse(r.isRequiereVinculacion());
        assertNull(r.getOtpauthUri());
        assertEquals(VerificacionCodigoServiceImpl.MENSAJE_CODIGO, r.getMensaje());
    }

    @Test
    void crearDesafio_sinVincular_incluyeQrYClave() {
        when(autenticadorService.vinculacionPendiente(any())).thenReturn(Optional.of(
                new AutenticadorService.Vinculacion("otpauth://totp/x", "ABCD EFGH")));

        DesafioVerificacionResponse r = service.crearDesafio(usuario(), Plataforma.WEB, null, false);

        assertTrue(r.isRequiereVinculacion());
        assertEquals("otpauth://totp/x", r.getOtpauthUri());
        assertEquals("ABCD EFGH", r.getClaveManual());
    }

    @Test
    void validar_codigoCorrecto_marcaElDesafioComoUsado() {
        CodigoVerificacion d = desafio();
        when(codigoRepository.bloquear(d.getId())).thenReturn(Optional.of(d));

        service.validar(d.getId(), "123456");

        verify(autenticadorService).verificar(5, "123456");
        assertNotNull(d.getFechaUso());
    }

    @Test
    void validar_codigoIncorrecto_cuentaIntentosYBloqueaAlTercero() {
        CodigoVerificacion d = desafio();
        when(codigoRepository.bloquear(d.getId())).thenReturn(Optional.of(d));
        doThrow(new CodigoVerificacionException("El codigo de Google Authenticator es incorrecto", HttpStatus.BAD_REQUEST))
                .when(autenticadorService).verificar(5, "000000");

        CodigoVerificacionException primero = assertThrows(CodigoVerificacionException.class,
                () -> service.validar(d.getId(), "000000"));
        assertTrue(primero.getMessage().contains("Te quedan 2 intentos"), primero.getMessage());
        assertThrows(CodigoVerificacionException.class, () -> service.validar(d.getId(), "000000"));
        CodigoVerificacionException tercero = assertThrows(CodigoVerificacionException.class,
                () -> service.validar(d.getId(), "000000"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, tercero.getHttpStatus());

        CodigoVerificacionException bloqueado = assertThrows(CodigoVerificacionException.class,
                () -> service.validar(d.getId(), "123456"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, bloqueado.getHttpStatus());
        assertNull(d.getFechaUso());
    }

    @Test
    void validar_desafioUsadoExpiradoOInexistente() {
        CodigoVerificacion usado = desafio();
        usado.setFechaUso(OffsetDateTime.ofInstant(AHORA, ZoneOffset.UTC));
        when(codigoRepository.bloquear(usado.getId())).thenReturn(Optional.of(usado));
        assertEquals(HttpStatus.GONE, assertThrows(CodigoVerificacionException.class,
                () -> service.validar(usado.getId(), "123456")).getHttpStatus());

        CodigoVerificacion expirado = desafio();
        expirado.setFechaExpiracion(OffsetDateTime.ofInstant(AHORA, ZoneOffset.UTC).minusSeconds(1));
        when(codigoRepository.bloquear(expirado.getId())).thenReturn(Optional.of(expirado));
        assertEquals(HttpStatus.GONE, assertThrows(CodigoVerificacionException.class,
                () -> service.validar(expirado.getId(), "123456")).getHttpStatus());

        UUID inexistente = UUID.randomUUID();
        when(codigoRepository.bloquear(inexistente)).thenReturn(Optional.empty());
        assertThrows(CodigoVerificacionException.class, () -> service.validar(inexistente, "123456"));
        verify(autenticadorService, never()).verificar(any(), any());
    }

    @Test
    void validar_sinAutenticadorVinculado_noCuentaComoIntento() {
        CodigoVerificacion d = desafio();
        when(codigoRepository.bloquear(d.getId())).thenReturn(Optional.of(d));
        doThrow(new CodigoVerificacionException("Primero vincula", HttpStatus.CONFLICT))
                .when(autenticadorService).verificar(5, "123456");

        assertEquals(HttpStatus.CONFLICT, assertThrows(CodigoVerificacionException.class,
                () -> service.validar(d.getId(), "123456")).getHttpStatus());
        assertEquals(0, d.getIntentosFallidos());
    }
}
