package com.proyecto.servicios.service.transaccion;

import com.proyecto.servicios.entity.onboarding.Cliente;
import com.proyecto.servicios.entity.onboarding.Cuenta;
import com.proyecto.servicios.entity.onboarding.Transaccion;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.exception.CorreoNoEnviadoException;
import com.proyecto.servicios.repositorys.onboarding.ClienteRepository;
import com.proyecto.servicios.repositorys.onboarding.CuentaRepository;
import com.proyecto.servicios.repositorys.onboarding.TransaccionRepository;
import com.proyecto.servicios.service.NotificadorCorreo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketCorreoServiceTest {

    private static final UUID ID = UUID.fromString("9b0f2c1e-aaaa-bbbb-cccc-1234567890ab");

    @Mock
    private TransaccionRepository transaccionRepository;
    @Mock
    private CuentaRepository cuentaRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private NotificadorCorreo notificador;

    private TicketCorreoService service;

    @BeforeEach
    void setUp() {
        service = new TicketCorreoService(transaccionRepository, cuentaRepository, clienteRepository, notificador,
                "America/Mexico_City", "https://img.test/servicios");
    }

    private void conCompraRechazada() {
        Transaccion tx = new Transaccion();
        tx.setId(ID);
        tx.setClienteId(7);
        tx.setCuentaId(3);
        tx.setEstado(EstadoTransaccion.RECHAZADA);
        tx.setMonto(new BigDecimal("100.00"));
        tx.setFechaCreacion(OffsetDateTime.of(2026, 11, 28, 18, 30, 0, 0, ZoneOffset.UTC));
        tx.setIdServicio(79);
        tx.setProducto("Telcel <$100>");
        tx.setServicio("Telcel");
        tx.setReferencia("******5678");
        tx.setCodigoProveedor("GP-NODIS");
        tx.setMensajeProveedor("El servicio de GestoPago no esta disponible");
        tx.setUpc("123456789012345");
        tx.setLeyendaProducto("Recarga valida por 30 dias");
        when(transaccionRepository.findById(ID)).thenReturn(Optional.of(tx));
        Cliente cliente = new Cliente();
        cliente.setId(7);
        cliente.setNombre("Jose");
        cliente.setApellidoPaterno("Balderas");
        cliente.setCorreo("jose@mail.com");
        when(clienteRepository.findById(7)).thenReturn(Optional.of(cliente));
        Cuenta cuenta = new Cuenta();
        cuenta.setId(3);
        cuenta.setNumeroCuenta("1000000009");
        cuenta.setSaldo(new BigDecimal("500.00"));
        when(cuentaRepository.findById(3)).thenReturn(Optional.of(cuenta));
    }

    @Test
    void enviaElTicketAlCorreoDelCliente_conTodoElDetalleYLaLeyenda() {
        conCompraRechazada();

        service.enviar(ID);

        ArgumentCaptor<String> asunto = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(notificador).enviar(eq("jose@mail.com"), asunto.capture(), texto.capture(), html.capture());

        assertTrue(asunto.getValue().contains("Operacion rechazada"));
        assertTrue(asunto.getValue().contains("9B0F2C1E"));
        for (String esperado : new String[]{"No se realizo ningun cargo", "Motivo del rechazo",
                "El servicio de GestoPago no esta disponible", "9B0F2C1E", "123456789012345", "******5678",
                "******0009", "Jose Balderas", "Recarga valida por 30 dias", "Cargo aplicado", "Saldo disponible",
                "12:30:00"}) {
            assertTrue(texto.getValue().contains(esperado), () -> "texto sin: " + esperado);
            assertTrue(html.getValue().contains(esperado), () -> "html sin: " + esperado);
        }
        assertTrue(html.getValue().contains("LEYENDA"));
        assertTrue(html.getValue().contains("https://img.test/servicios/79.png"));
        // Los datos de GestoPago se escapan en el HTML
        assertTrue(html.getValue().contains("Telcel &lt;$100&gt;"));
        assertFalse(html.getValue().contains("Telcel <$100>"));
    }

    @Test
    void siElCorreoFalla_noLanzaError() {
        conCompraRechazada();
        doThrow(new CorreoNoEnviadoException()).when(notificador).enviar(anyString(), anyString(), anyString(), anyString());

        assertDoesNotThrow(() -> service.enviar(ID));
    }

    @Test
    void sinTransaccion_noEnvia() {
        when(transaccionRepository.findById(any())).thenReturn(Optional.empty());

        service.enviar(UUID.randomUUID());

        verify(notificador, never()).enviar(anyString(), anyString(), anyString(), anyString());
    }
}
