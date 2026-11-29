package com.proyecto.servicios.service.transaccion;

import com.proyecto.servicios.entity.onboarding.AutorizacionTransaccion;
import com.proyecto.servicios.exception.CodigoVerificacionException;
import com.proyecto.servicios.exception.NipException;
import com.proyecto.servicios.exception.TransaccionException;
import com.proyecto.servicios.model.transaccion.AutorizacionTransaccionRequest;
import com.proyecto.servicios.model.transaccion.AutorizacionTransaccionResponse;
import com.proyecto.servicios.model.transaccion.CrearTransaccionRequest;
import com.proyecto.servicios.model.transaccion.DatosCompra;
import com.proyecto.servicios.repositorys.onboarding.AutorizacionTransaccionRepository;
import com.proyecto.servicios.service.AutenticadorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AutorizacionTransaccionServiceTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T18:00:00Z");

    @Mock
    private AutorizacionTransaccionRepository repository;
    @Mock
    private NipService nipService;
    @Mock
    private TransaccionService transaccionService;
    @Mock
    private AutenticadorService autenticadorService;

    private AutorizacionTransaccionService service;
    private final JwtAuthenticationToken auth = new JwtAuthenticationToken(
            Jwt.withTokenValue("jwt").header("alg", "HS256").subject("5").claim("clienteId", 7).build(),
            List.of(new SimpleGrantedAuthority("ROLE_CLIENTE")));

    @BeforeEach
    void setUp() {
        service = new AutorizacionTransaccionService(repository, nipService, transaccionService, autenticadorService,
                Clock.fixed(AHORA, ZoneOffset.UTC), Duration.ofMinutes(3));
    }

    private static <T extends DatosCompra> T datos(T request) {
        request.setNumeroCuenta("1000000009");
        request.setIdServicio(79);
        request.setIdProducto(200);
        request.setDestino("5512345678");
        request.setMonto(new BigDecimal("100.00"));
        return request;
    }

    @Test
    void autorizar_validaCompraYNip_yCreaLaAutorizacionDe3Minutos() {
        AutorizacionTransaccionRequest request = datos(new AutorizacionTransaccionRequest());
        request.setNip("2580");
        when(transaccionService.huella(eq("1000000009"), any())).thenReturn("huella-1");

        AutorizacionTransaccionResponse response = service.autorizar(request, auth);

        verify(transaccionService).validarCompra(request);
        verify(nipService).verificar(5, "2580");
        assertEquals(180, response.getVigenciaSegundos());
        assertEquals(OffsetDateTime.ofInstant(AHORA, ZoneOffset.UTC).plusMinutes(3), response.getExpiraEn());
        ArgumentCaptor<AutorizacionTransaccion> guardada = ArgumentCaptor.forClass(AutorizacionTransaccion.class);
        verify(repository).save(guardada.capture());
        assertEquals("huella-1", guardada.getValue().getHuellaSolicitud());
        assertEquals(response.getAutorizacionId(), guardada.getValue().getId());
        assertNull(guardada.getValue().getTokenHash());
    }

    @Test
    void autorizar_compraInvalida_noGastaIntentoDeNip() {
        AutorizacionTransaccionRequest request = datos(new AutorizacionTransaccionRequest());
        request.setNip("2580");
        doThrow(new TransaccionException("monto", HttpStatus.UNPROCESSABLE_ENTITY))
                .when(transaccionService).validarCompra(request);

        assertThrows(TransaccionException.class, () -> service.autorizar(request, auth));
        verify(nipService, never()).verificar(any(), anyString());
        verify(repository, never()).save(any());
    }

    private AutorizacionTransaccion autorizacion(OffsetDateTime expira) {
        AutorizacionTransaccion a = new AutorizacionTransaccion();
        a.setId(UUID.randomUUID());
        a.setUsuarioId(5);
        a.setHuellaSolicitud("huella-1");
        a.setFechaExpiracion(expira);
        return a;
    }

    private CrearTransaccionRequest compra(AutorizacionTransaccion a, String codigo) {
        CrearTransaccionRequest request = datos(new CrearTransaccionRequest());
        request.setAutorizacionId(a.getId());
        request.setCodigoAutenticador(codigo);
        return request;
    }

    private OffsetDateTime enSegundos(int segundos) {
        return OffsetDateTime.ofInstant(AHORA, ZoneOffset.UTC).plusSeconds(segundos);
    }

    @Test
    void consumir_codigoDeGoogleAuthenticatorCorrecto_unSoloUso() {
        AutorizacionTransaccion a = autorizacion(enSegundos(60));
        when(repository.bloquear(a.getId())).thenReturn(Optional.of(a));
        when(transaccionService.huella(eq("1000000009"), any())).thenReturn("huella-1");

        service.consumir(compra(a, "123456"), "idem-1234", auth);

        verify(autenticadorService).verificar(5, "123456");
        assertNotNull(a.getFechaUso());
        // Reintento de la misma compra (misma Idempotency-Key): permitido sin volver a validar
        assertDoesNotThrow(() -> service.consumir(compra(a, "123456"), "idem-1234", auth));
        // Otra compra con la misma autorizacion: rechazada
        NipException e = assertThrows(NipException.class, () -> service.consumir(compra(a, "123456"), "idem-otra", auth));
        assertEquals(HttpStatus.GONE, e.getHttpStatus());
    }

    @Test
    void consumir_codigoIncorrecto_cuentaIntentosYAlTerceroPideNipDeNuevo() {
        AutorizacionTransaccion a = autorizacion(enSegundos(60));
        when(repository.bloquear(a.getId())).thenReturn(Optional.of(a));
        when(transaccionService.huella(eq("1000000009"), any())).thenReturn("huella-1");
        doThrow(new CodigoVerificacionException("El codigo de Google Authenticator es incorrecto", HttpStatus.BAD_REQUEST))
                .when(autenticadorService).verificar(5, "000000");

        NipException primero = assertThrows(NipException.class, () -> service.consumir(compra(a, "000000"), "k-12345678", auth));
        assertEquals(HttpStatus.BAD_REQUEST, primero.getHttpStatus());
        assertTrue(primero.getMessage().contains("Te quedan 2 intentos"), primero.getMessage());
        assertThrows(NipException.class, () -> service.consumir(compra(a, "000000"), "k-12345678", auth));
        NipException tercero = assertThrows(NipException.class, () -> service.consumir(compra(a, "000000"), "k-12345678", auth));
        assertEquals(HttpStatus.GONE, tercero.getHttpStatus());
        assertNull(a.getFechaUso());
    }

    @Test
    void consumir_expiradaODatosDistintosODeOtroUsuario() {
        AutorizacionTransaccion expirada = autorizacion(enSegundos(-1));
        when(repository.bloquear(expirada.getId())).thenReturn(Optional.of(expirada));
        assertTrue(assertThrows(NipException.class, () -> service.consumir(compra(expirada, "123456"), "k-12345678", auth))
                .getMessage().contains("termino"));

        AutorizacionTransaccion otraHuella = autorizacion(enSegundos(60));
        when(repository.bloquear(otraHuella.getId())).thenReturn(Optional.of(otraHuella));
        when(transaccionService.huella(eq("1000000009"), any())).thenReturn("otra");
        assertEquals(HttpStatus.CONFLICT, assertThrows(NipException.class,
                () -> service.consumir(compra(otraHuella, "123456"), "k-12345678", auth)).getHttpStatus());

        AutorizacionTransaccion ajena = autorizacion(enSegundos(60));
        ajena.setUsuarioId(99);
        when(repository.bloquear(ajena.getId())).thenReturn(Optional.of(ajena));
        assertEquals(HttpStatus.GONE, assertThrows(NipException.class,
                () -> service.consumir(compra(ajena, "123456"), "k-12345678", auth)).getHttpStatus());
        verify(autenticadorService, never()).verificar(any(), any());
    }
}
