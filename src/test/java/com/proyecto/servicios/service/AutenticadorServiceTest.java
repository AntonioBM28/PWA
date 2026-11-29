package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.onboarding.Autenticador;
import com.proyecto.servicios.entity.onboarding.Usuario;
import com.proyecto.servicios.exception.CodigoVerificacionException;
import com.proyecto.servicios.repositorys.onboarding.AutenticadorRepository;
import com.proyecto.servicios.security.CifradorSecretos;
import com.proyecto.servicios.security.Totp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AutenticadorServiceTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T18:00:00Z");
    private static final byte[] SECRETO = "12345678901234567890".getBytes();

    @Mock
    private AutenticadorRepository repository;

    private final CifradorSecretos cifrador = new CifradorSecretos(Base64.getEncoder().encodeToString(new byte[32]));
    private AutenticadorService service;

    @BeforeEach
    void setUp() {
        service = new AutenticadorService(repository, cifrador, Clock.fixed(AHORA, ZoneOffset.UTC), "PagosApp");
    }

    private Autenticador autenticador(boolean activo) {
        Autenticador a = new Autenticador();
        a.setUsuarioId(5);
        a.setSecretoCifrado(cifrador.cifrar(SECRETO));
        a.setActivo(activo);
        return a;
    }

    private static Usuario usuario() {
        Usuario u = new Usuario();
        u.setId(5);
        u.setCorreo("jose@mail.com");
        return u;
    }

    private static String codigoActual() {
        return Totp.codigo(SECRETO, Totp.paso(AHORA));
    }

    @Test
    void vinculacion_primeraVez_creaSecretoCifradoYDevuelveQr() {
        when(repository.findById(5)).thenReturn(Optional.empty());
        when(repository.save(any(Autenticador.class))).thenAnswer(i -> i.getArgument(0));

        AutenticadorService.Vinculacion v = service.vinculacionPendiente(usuario()).orElseThrow();

        ArgumentCaptor<Autenticador> guardado = ArgumentCaptor.forClass(Autenticador.class);
        verify(repository).save(guardado.capture());
        assertFalse(guardado.getValue().isActivo());
        String clave = v.claveManual().replace(" ", "");
        // El secreto se guarda cifrado, nunca en claro
        assertFalse(guardado.getValue().getSecretoCifrado().contains(clave));
        assertTrue(v.otpauthUri().startsWith("otpauth://totp/PagosApp:jose%40mail.com?secret=" + clave));
        assertEquals(32, clave.length());
    }

    @Test
    void vinculacion_pendienteReutilizaElSecreto_yActivoNoDevuelveNada() {
        Autenticador pendiente = autenticador(false);
        when(repository.findById(5)).thenReturn(Optional.of(pendiente));
        assertEquals(Totp.base32(SECRETO), service.vinculacionPendiente(usuario()).orElseThrow().claveManual().replace(" ", ""));
        verify(repository, never()).save(any());

        when(repository.findById(5)).thenReturn(Optional.of(autenticador(true)));
        assertTrue(service.vinculacionPendiente(usuario()).isEmpty());
    }

    @Test
    void verificar_codigoCorrecto_activaYGuardaElPeriodo() {
        Autenticador a = autenticador(false);
        when(repository.bloquear(5)).thenReturn(Optional.of(a));

        service.verificar(5, codigoActual());

        assertTrue(a.isActivo());
        assertEquals(Totp.paso(AHORA), a.getUltimoPaso());
    }

    @Test
    void verificar_codigoRepetidoOIncorrecto() {
        Autenticador a = autenticador(true);
        when(repository.bloquear(5)).thenReturn(Optional.of(a));
        service.verificar(5, codigoActual());

        CodigoVerificacionException repetido = assertThrows(CodigoVerificacionException.class,
                () -> service.verificar(5, codigoActual()));
        assertEquals(AutenticadorService.MENSAJE_REPETIDO, repetido.getMessage());

        CodigoVerificacionException incorrecto = assertThrows(CodigoVerificacionException.class,
                () -> service.verificar(5, "000000".equals(codigoActual()) ? "111111" : "000000"));
        assertEquals(HttpStatus.BAD_REQUEST, incorrecto.getHttpStatus());
    }

    @Test
    void verificar_sinAutenticador() {
        when(repository.bloquear(5)).thenReturn(Optional.empty());

        CodigoVerificacionException e = assertThrows(CodigoVerificacionException.class,
                () -> service.verificar(5, "123456"));
        assertEquals(HttpStatus.CONFLICT, e.getHttpStatus());
    }

    @Test
    void agrupar() {
        assertEquals("ABCD EFGH IJ", AutenticadorService.agrupar("ABCDEFGHIJ"));
    }
}
