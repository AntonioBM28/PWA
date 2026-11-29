package com.proyecto.servicios.service.transaccion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.entity.mongo.CatProducto;
import com.proyecto.servicios.entity.onboarding.Transaccion;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.exception.TransaccionException;
import com.proyecto.servicios.model.transaccion.CrearTransaccionRequest;
import com.proyecto.servicios.model.transaccion.TransaccionResponse;
import com.proyecto.servicios.repositorys.mongo.CatProductoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransaccionServiceTest {

    private CatProductoRepository catalogo;
    private TransaccionPersistenceService persistencia;
    private TransaccionService service;
    private CrearTransaccionRequest request;
    private CatProducto producto;
    private JwtAuthenticationToken cliente;

    @BeforeEach
    void setUp() {
        catalogo = mock(CatProductoRepository.class);
        persistencia = mock(TransaccionPersistenceService.class);
        service = new TransaccionService(catalogo, persistencia, new ObjectMapper(),
                new BigDecimal("1.00"), new BigDecimal("10000.00"));
        producto = new CatProducto();
        producto.setIdProducto(200);
        producto.setIdServicio(71);
        producto.setNombre("Telcel $50");
        producto.setServicio("Telcel");
        producto.setTipoFront(1);
        producto.setTipoReferencia("a");
        producto.setPrecio(new BigDecimal("50.00"));
        producto.setLeyenda("  Recarga valida por 30 dias  ");
        request = new CrearTransaccionRequest();
        request.setNumeroCuenta("1234567890");
        request.setIdProducto(200);
        request.setIdServicio(71);
        request.setDestino("5512345678");
        request.setMonto(new BigDecimal("50.00"));
        Jwt jwt = Jwt.withTokenValue("jwt").header("alg", "HS256").claim("clienteId", 9).build();
        cliente = new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CLIENTE")));
    }

    private Transaccion rechazada() {
        Transaccion tx = new Transaccion();
        tx.setId(UUID.randomUUID());
        tx.setClienteId(9);
        tx.setCuentaId(3);
        tx.setIdServicio(71);
        tx.setMonto(new BigDecimal("50.00"));
        tx.setEstado(EstadoTransaccion.RECHAZADA);
        tx.setCodigoProveedor(TransaccionService.CODIGO_NO_DISPONIBLE);
        tx.setMensajeProveedor(TransaccionService.MOTIVO_NO_DISPONIBLE);
        tx.setLeyendaProducto("Recarga valida por 30 dias");
        tx.setFechaCreacion(OffsetDateTime.now());
        return tx;
    }

    @Test
    void comprar_registraRechazoSinCargo_conElTicketCompleto() {
        when(catalogo.findById(200)).thenReturn(Optional.of(producto));
        when(persistencia.buscarPorClave("1234567890", 9, false, "idempo-123")).thenReturn(Optional.empty());
        Transaccion tx = rechazada();
        when(persistencia.registrarRechazo(eq("1234567890"), eq(9), eq(false), eq("idempo-123"), anyString(),
                anyString(), eq(new BigDecimal("50.00")), any(), eq(TransaccionService.CODIGO_NO_DISPONIBLE),
                eq(TransaccionService.MOTIVO_NO_DISPONIBLE)))
                .thenReturn(new TransaccionPersistenceService.Reserva(tx, false));
        when(persistencia.infoTicket(3)).thenReturn(new TransaccionPersistenceService.InfoTicket(
                "1000000009", new BigDecimal("500.00"), "Jose Balderas"));

        TransaccionResponse r = service.comprar("1234567890", "idempo-123", request, cliente);

        assertEquals(EstadoTransaccion.RECHAZADA, r.getEstado());
        assertEquals(TransaccionService.CODIGO_RECHAZO, r.getCodigo());
        assertEquals(TransaccionService.MOTIVO_NO_DISPONIBLE, r.getMotivo());
        assertEquals("******0009", r.getNumeroCuenta());
        assertEquals(new BigDecimal("500.00"), r.getSaldoDisponible());
        assertEquals("Recarga valida por 30 dias", r.getLeyendaProducto());
        assertTrue(r.getImagenUrl().endsWith("/71.png"));
        assertFalse(r.isRepetida());

        ArgumentCaptor<TransaccionPersistenceService.DatosOperacion> datos =
                ArgumentCaptor.forClass(TransaccionPersistenceService.DatosOperacion.class);
        ArgumentCaptor<String> referencia = ArgumentCaptor.forClass(String.class);
        verify(persistencia).registrarRechazo(any(), any(), anyBoolean(), any(), any(), referencia.capture(), any(),
                datos.capture(), any(), any());
        assertEquals("******5678", datos.getValue().referencia());
        assertEquals("Recarga valida por 30 dias", datos.getValue().leyendaProducto());
        assertEquals("Telcel $50", datos.getValue().producto());
        assertTrue(referencia.getValue().matches("^[0-9]{15}$"));
    }

    @Test
    void comprar_reintentoConLaMismaClave_devuelveElTicketOriginalMarcadoComoRepetido() {
        Transaccion anterior = rechazada();
        anterior.setHuellaSolicitud(service.huella("1234567890", request));
        when(persistencia.buscarPorClave("1234567890", 9, false, "idempo-123")).thenReturn(Optional.of(anterior));

        TransaccionResponse r = service.comprar("1234567890", "idempo-123", request, cliente);

        assertTrue(r.isRepetida());
        assertEquals(anterior.getId(), r.getId());
        verify(persistencia, never()).registrarRechazo(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void comprar_mismaClaveConOtrosDatos_conflicto() {
        Transaccion anterior = rechazada();
        anterior.setHuellaSolicitud("otra-huella");
        when(persistencia.buscarPorClave("1234567890", 9, false, "idempo-123")).thenReturn(Optional.of(anterior));

        TransaccionException e = assertThrows(TransaccionException.class,
                () -> service.comprar("1234567890", "idempo-123", request, cliente));
        assertEquals(HttpStatus.CONFLICT, e.getHttpStatus());
    }

    @Test
    void comprar_claveDeIdempotenciaInvalida() {
        assertThrows(TransaccionException.class, () -> service.comprar("1234567890", "corta", request, cliente));
        assertThrows(TransaccionException.class, () -> service.comprar("1234567890", "clave con espacios", request, cliente));
    }

    @Test
    void validarCompra_reglasDelProducto() {
        when(catalogo.findById(200)).thenReturn(Optional.of(producto));

        producto.setPrecio(new BigDecimal("100.00"));
        assertTrue(assertThrows(TransaccionException.class, () -> service.validarCompra(request))
                .getMessage().contains("precio vigente"));
        producto.setPrecio(new BigDecimal("50.00"));

        request.setDestino("123");
        assertTrue(assertThrows(TransaccionException.class, () -> service.validarCompra(request))
                .getMessage().contains("10 dígitos"));
        request.setDestino("5512345678");

        request.setIdServicio(99);
        assertTrue(assertThrows(TransaccionException.class, () -> service.validarCompra(request))
                .getMessage().contains("no corresponde"));
        request.setIdServicio(71);

        producto.setTipoFront(3);
        assertTrue(assertThrows(TransaccionException.class, () -> service.validarCompra(request))
                .getMessage().contains("especializado"));
    }

    @Test
    void validarCompra_pagoDeServicio_montoEnRangoYReferencia() {
        producto.setTipoFront(2);
        producto.setTipoReferencia("c");
        when(catalogo.findById(200)).thenReturn(Optional.of(producto));
        request.setDestino(null);

        request.setMonto(new BigDecimal("0.50"));
        assertTrue(assertThrows(TransaccionException.class, () -> service.validarCompra(request))
                .getMessage().contains("fuera del rango"));
        request.setMonto(new BigDecimal("20000.00"));
        assertThrows(TransaccionException.class, () -> service.validarCompra(request));

        request.setMonto(new BigDecimal("350.00"));
        assertTrue(assertThrows(TransaccionException.class, () -> service.validarCompra(request))
                .getMessage().contains("referencia"));
        request.setReferencia("ABC123");
        assertEquals(producto, service.validarCompra(request));
    }

    @Test
    void validarCompra_productoInexistente() {
        when(catalogo.findById(200)).thenReturn(Optional.empty());

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,
                assertThrows(TransaccionException.class, () -> service.validarCompra(request)).getHttpStatus());
    }

    @Test
    void huella_dependeDeLosDatosDeLaCompra() {
        String original = service.huella("1234567890", request);
        assertEquals(original, service.huella("1234567890", request));
        request.setMonto(new BigDecimal("50.0"));
        assertEquals(original, service.huella("1234567890", request));
        request.setDestino("5598765432");
        assertFalse(original.equals(service.huella("1234567890", request)));
    }

    @Test
    void consultar_devuelveElTicket() {
        Transaccion tx = rechazada();
        when(persistencia.buscar(tx.getId(), 9, false)).thenReturn(tx);

        TransaccionResponse r = service.consultar(tx.getId(), cliente);

        assertEquals(tx.getId(), r.getId());
        assertEquals("Operación rechazada; no se realizó ningún cargo", r.getMensaje());
    }

    @Test
    void enmascarar_referencia() {
        assertEquals("******5678", TransaccionService.enmascarar("5512345678"));
        assertEquals("12", TransaccionService.enmascarar(" 12 "));
        assertNull(TransaccionService.enmascarar(null));
    }

    @Test
    void respuesta_motivoSoloEnRechazos() {
        Transaccion aprobada = rechazada();
        aprobada.setEstado(EstadoTransaccion.APROBADA);

        TransaccionResponse r = TransaccionService.respuestaBase(aprobada);

        assertNull(r.getMotivo());
        assertEquals(TransaccionService.CODIGO_EXITO, r.getCodigo());
    }
}
