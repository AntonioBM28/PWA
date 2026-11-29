package com.proyecto.servicios.service.transaccion;

import com.proyecto.servicios.entity.onboarding.Cliente;
import com.proyecto.servicios.entity.onboarding.Cuenta;
import com.proyecto.servicios.entity.onboarding.Transaccion;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.enums.EstatusCuenta;
import com.proyecto.servicios.exception.TransaccionException;
import com.proyecto.servicios.repositorys.onboarding.CuentaRepository;
import com.proyecto.servicios.repositorys.onboarding.TransaccionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransaccionPersistenceServiceTest {

    private static final TransaccionPersistenceService.DatosOperacion DATOS =
            new TransaccionPersistenceService.DatosOperacion(200, 71, "Telcel $50", "Telcel", "******5678",
                    "Recarga valida por 30 dias");

    private CuentaRepository cuentaRepository;
    private TransaccionRepository transaccionRepository;
    private TransaccionPersistenceService service;
    private Cliente cliente;
    private Cuenta cuenta;

    @BeforeEach
    void setUp() {
        cuentaRepository = mock(CuentaRepository.class);
        transaccionRepository = mock(TransaccionRepository.class);
        service = new TransaccionPersistenceService(cuentaRepository, transaccionRepository);

        cliente = new Cliente();
        cliente.setId(10);
        cliente.setActivo(true);
        cliente.setNombre("Jose");
        cliente.setApellidoPaterno("Balderas");

        cuenta = new Cuenta();
        cuenta.setId(100);
        cuenta.setNumeroCuenta("0123456789");
        cuenta.setCliente(cliente);
        cuenta.setEstatus(EstatusCuenta.ACTIVA);
        cuenta.setSaldo(new BigDecimal("500.00"));
    }

    private TransaccionPersistenceService.Reserva registrar(Integer clienteAutenticado, boolean ejecutivo, String monto) {
        return service.registrarRechazo("0123456789", clienteAutenticado, ejecutivo, "clave-1", "huella-1",
                "123456789012345", new BigDecimal(monto), DATOS, "NO-DISP", "Proveedor no disponible");
    }

    @Test
    void registrarRechazo_guardaLaOperacionSinDescontarSaldo() {
        when(cuentaRepository.bloquearPorNumeroCuenta("0123456789")).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.findByClienteIdAndClaveIdempotencia(10, "clave-1")).thenReturn(Optional.empty());

        var reserva = registrar(10, false, "100.00");

        assertFalse(reserva.repetida());
        assertEquals(new BigDecimal("500.00"), cuenta.getSaldo());
        ArgumentCaptor<Transaccion> guardada = ArgumentCaptor.forClass(Transaccion.class);
        verify(transaccionRepository).saveAndFlush(guardada.capture());
        Transaccion tx = guardada.getValue();
        assertEquals(EstadoTransaccion.RECHAZADA, tx.getEstado());
        assertEquals(10, tx.getClienteId());
        assertEquals(100, tx.getCuentaId());
        assertEquals("123456789012345", tx.getUpc());
        assertEquals("NO-DISP", tx.getCodigoProveedor());
        assertEquals("Proveedor no disponible", tx.getMensajeProveedor());
        assertEquals("Telcel $50", tx.getProducto());
        assertEquals("******5678", tx.getReferencia());
        assertEquals("Recarga valida por 30 dias", tx.getLeyendaProducto());
    }

    @Test
    void registrarRechazo_reintentoConLaMismaClave() {
        when(cuentaRepository.bloquearPorNumeroCuenta("0123456789")).thenReturn(Optional.of(cuenta));
        Transaccion existente = new Transaccion();
        existente.setHuellaSolicitud("huella-1");
        when(transaccionRepository.findByClienteIdAndClaveIdempotencia(10, "clave-1")).thenReturn(Optional.of(existente));

        var reserva = registrar(10, false, "100.00");

        assertTrue(reserva.repetida());
        assertSame(existente, reserva.transaccion());
        verify(transaccionRepository, never()).saveAndFlush(any());

        existente.setHuellaSolicitud("otra");
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(TransaccionException.class, () -> registrar(10, false, "100.00")).getHttpStatus());
    }

    @Test
    void registrarRechazo_validaCuentaClienteYSaldo() {
        when(cuentaRepository.bloquearPorNumeroCuenta("0123456789")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(TransaccionException.class, () -> registrar(10, false, "100.00")).getHttpStatus());

        when(cuentaRepository.bloquearPorNumeroCuenta("0123456789")).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.findByClienteIdAndClaveIdempotencia(10, "clave-1")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(TransaccionException.class, () -> registrar(99, false, "100.00")).getHttpStatus());
        assertThrows(TransaccionException.class, () -> registrar(null, false, "100.00"));

        assertTrue(assertThrows(TransaccionException.class, () -> registrar(10, false, "600.00"))
                .getMessage().contains("Saldo insuficiente"));

        cuenta.setEstatus(EstatusCuenta.INACTIVA);
        assertTrue(assertThrows(TransaccionException.class, () -> registrar(10, false, "100.00"))
                .getMessage().contains("cuenta no está activa"));

        cliente.setActivo(false);
        assertTrue(assertThrows(TransaccionException.class, () -> registrar(10, false, "100.00"))
                .getMessage().contains("cliente no está activo"));
        verify(transaccionRepository, never()).saveAndFlush(any());
    }

    @Test
    void infoTicket() {
        when(cuentaRepository.findById(100)).thenReturn(Optional.of(cuenta));
        when(cuentaRepository.findById(1)).thenReturn(Optional.empty());

        var info = service.infoTicket(100);

        assertEquals("0123456789", info.numeroCuenta());
        assertEquals(new BigDecimal("500.00"), info.saldoDisponible());
        assertEquals("Jose Balderas", info.nombreCliente());
        assertNull(service.infoTicket(1));
    }

    @Test
    void buscarPorClave_validaQueLaCuentaSeaDelCliente() {
        when(cuentaRepository.findByNumeroCuenta("0123456789")).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.buscarPorClave(10, "clave-1")).thenReturn(Optional.empty());

        assertTrue(service.buscarPorClave("0123456789", 10, false, "clave-1").isEmpty());
        assertThrows(TransaccionException.class, () -> service.buscarPorClave("0123456789", 99, false, "clave-1"));
        assertTrue(service.buscarPorClave("0123456789", null, true, "clave-1").isEmpty());

        when(cuentaRepository.findByNumeroCuenta("0000000000")).thenReturn(Optional.empty());
        assertThrows(TransaccionException.class, () -> service.buscarPorClave("0000000000", 10, false, "clave-1"));
    }

    @Test
    void buscar_soloLaPropiaSalvoEjecutivo() {
        UUID id = UUID.randomUUID();
        Transaccion tx = new Transaccion();
        tx.setId(id);
        tx.setClienteId(10);
        when(transaccionRepository.findById(id)).thenReturn(Optional.of(tx));

        assertSame(tx, service.buscar(id, 10, false));
        assertSame(tx, service.buscar(id, null, true));
        assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(TransaccionException.class, () -> service.buscar(id, 99, false)).getHttpStatus());

        UUID otro = UUID.randomUUID();
        when(transaccionRepository.findById(otro)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(TransaccionException.class, () -> service.buscar(otro, 10, false)).getHttpStatus());
    }
}
