package com.proyecto.servicios.service.transaccion;

import com.proyecto.servicios.entity.onboarding.Cliente;
import com.proyecto.servicios.entity.onboarding.Transaccion;
import com.proyecto.servicios.repositorys.onboarding.ClienteRepository;
import com.proyecto.servicios.repositorys.onboarding.CuentaRepository;
import com.proyecto.servicios.repositorys.onboarding.TransaccionRepository;
import com.proyecto.servicios.service.Impl.ProductoServiceImpl;
import com.proyecto.servicios.service.NotificadorCorreo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Envia el ticket de una compra al correo del cliente. Corre en segundo plano (@Async) para no
 * retrasar la respuesta de la compra; si el correo falla, la compra no se ve afectada y solo se
 * registra en el log.
 */
@Service
@Slf4j
public class TicketCorreoService {

    private final TransaccionRepository transaccionRepository;
    private final CuentaRepository cuentaRepository;
    private final ClienteRepository clienteRepository;
    private final NotificadorCorreo notificador;
    private final ZoneId zona;
    private final String urlImagenes;

    public TicketCorreoService(TransaccionRepository transaccionRepository,
                               CuentaRepository cuentaRepository,
                               ClienteRepository clienteRepository,
                               NotificadorCorreo notificador,
                               @Value("${onboarding.zona-horaria:America/Mexico_City}") String zonaHoraria,
                               @Value("${gestopago.imagenes.url-base:" + ProductoServiceImpl.URL_IMAGENES_DEFAULT + "}")
                               String urlImagenes) {
        this.transaccionRepository = transaccionRepository;
        this.cuentaRepository = cuentaRepository;
        this.clienteRepository = clienteRepository;
        this.notificador = notificador;
        this.zona = ZoneId.of(zonaHoraria);
        this.urlImagenes = urlImagenes.endsWith("/") ? urlImagenes : urlImagenes + "/";
    }

    @Async
    @Transactional(readOnly = true)
    public void enviar(UUID transaccionId) {
        try {
            Transaccion tx = transaccionRepository.findById(transaccionId).orElse(null);
            if (tx == null) {
                log.warn("Ticket no enviado: no se encontro la transaccion id={}", transaccionId);
                return;
            }
            Cliente cliente = clienteRepository.findById(tx.getClienteId()).orElse(null);
            if (cliente == null || cliente.getCorreo() == null || cliente.getCorreo().isBlank()) {
                log.warn("Ticket no enviado: el cliente id={} no tiene correo registrado", tx.getClienteId());
                return;
            }
            log.info("Enviando ticket por correo: transaccion id={}", transaccionId);
            TicketCorreo.Datos datos = datos(tx, cliente);
            notificador.enviar(cliente.getCorreo(), TicketCorreo.asunto(datos), TicketCorreo.texto(datos, zona),
                    TicketCorreo.html(datos, zona));
            log.info("Ticket enviado por correo: transaccion id={}", transaccionId);
        } catch (RuntimeException e) {
            log.error("No se pudo enviar el ticket por correo: transaccion id={}, tipo={}, causa={}", transaccionId,
                    e.getClass().getSimpleName(), e.getCause() == null ? "-" : e.getCause().getClass().getSimpleName());
        }
    }

    TicketCorreo.Datos datos(Transaccion tx, Cliente cliente) {
        var cuenta = cuentaRepository.findById(tx.getCuentaId()).orElse(null);
        List<String> leyendas = new LinkedHashSet<>(Stream.of(tx.getLeyendaProducto(), tx.getLeyenda())
                .filter(l -> l != null && !l.isBlank())
                .map(String::trim)
                .toList()).stream().toList();
        return new TicketCorreo.Datos(
                tx.getId().toString(),
                tx.getEstado(),
                tx.getFechaCreacion(),
                tx.getMonto(),
                tx.getProducto(),
                tx.getServicio(),
                tx.getIdServicio() == null ? null : urlImagenes + tx.getIdServicio() + ".png",
                tx.getReferencia(),
                cuenta == null ? null : TransaccionService.enmascarar(cuenta.getNumeroCuenta()),
                String.join(" ", cliente.getNombre(), cliente.getApellidoPaterno()),
                cuenta == null ? null : cuenta.getSaldo(),
                tx.getNumeroAutorizacion(),
                tx.getFolio(),
                tx.getCodigoProveedor(),
                tx.getEstado() == com.proyecto.servicios.enums.EstadoTransaccion.RECHAZADA ? tx.getMensajeProveedor() : null,
                tx.getUpc(),
                leyendas);
    }
}
