package com.proyecto.servicios.service.transaccion;

import com.proyecto.servicios.entity.onboarding.Cuenta;
import com.proyecto.servicios.entity.onboarding.Transaccion;
import com.proyecto.servicios.enums.EstatusCuenta;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.exception.TransaccionException;
import com.proyecto.servicios.repositorys.onboarding.CuentaRepository;
import com.proyecto.servicios.repositorys.onboarding.TransaccionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Registro y consulta de las compras en la base de datos. */
@Service
public class TransaccionPersistenceService {
    private final CuentaRepository cuentaRepository;
    private final TransaccionRepository transaccionRepository;

    public TransaccionPersistenceService(CuentaRepository cuentaRepository,
                                         TransaccionRepository transaccionRepository) {
        this.cuentaRepository = cuentaRepository;
        this.transaccionRepository = transaccionRepository;
    }

    /** Producto comprado, para el ticket y el historial de operaciones. */
    public record DatosOperacion(Integer idProducto, Integer idServicio, String producto, String servicio,
                                 String referencia, String leyendaProducto) {
    }

    /** La transaccion registrada y si ya existia (reintento con la misma Idempotency-Key). */
    public record Reserva(Transaccion transaccion, boolean repetida) {
    }

    /**
     * Registra una compra RECHAZADA porque no hay proveedor que la procese. Aplica todas las
     * validaciones de una compra (cuenta propia, cliente y cuenta activos, saldo suficiente e
     * idempotencia), pero NO descuenta saldo: queda en el historial y sirve para el ticket.
     */
    @Transactional
    public Reserva registrarRechazo(String numeroCuenta, Integer clienteAutenticado, boolean ejecutivo,
                                    String clave, String huella, String referenciaOperacion, BigDecimal monto,
                                    DatosOperacion datos, String codigo, String motivo) {
        Cuenta cuenta = cuentaRepository.bloquearPorNumeroCuenta(numeroCuenta)
                .orElseThrow(() -> new TransaccionException("La cuenta no existe", HttpStatus.NOT_FOUND));
        Integer clienteId = cuenta.getCliente().getId();
        if (!ejecutivo && (clienteAutenticado == null || !clienteAutenticado.equals(clienteId))) {
            throw new TransaccionException("No tiene autorización para operar esta cuenta", HttpStatus.FORBIDDEN);
        }
        var existente = transaccionRepository.findByClienteIdAndClaveIdempotencia(clienteId, clave);
        if (existente.isPresent()) {
            if (!existente.get().getHuellaSolicitud().equals(huella)) {
                throw new TransaccionException("La clave de idempotencia ya se usó con otros datos", HttpStatus.CONFLICT);
            }
            return new Reserva(existente.get(), true);
        }
        if (!Boolean.TRUE.equals(cuenta.getCliente().getActivo())) {
            throw new TransaccionException("El cliente no está activo", HttpStatus.FORBIDDEN);
        }
        if (cuenta.getEstatus() != EstatusCuenta.ACTIVA) {
            throw new TransaccionException("La cuenta no está activa", HttpStatus.FORBIDDEN);
        }
        if (cuenta.getSaldo() == null || cuenta.getSaldo().compareTo(monto) < 0) {
            throw new TransaccionException("Saldo insuficiente", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        Transaccion tx = new Transaccion();
        tx.setId(UUID.randomUUID());
        tx.setClienteId(clienteId);
        tx.setCuentaId(cuenta.getId());
        tx.setClaveIdempotencia(clave);
        tx.setHuellaSolicitud(huella);
        tx.setUpc(referenciaOperacion);
        // Columnas heredadas del envio a GestoPago (obsoleto): la operacion nunca se envia
        tx.setRandomProveedor("0");
        tx.setPayloadCifrado("NO_ENVIADO");
        tx.setMonto(monto);
        tx.setEstado(EstadoTransaccion.RECHAZADA);
        tx.setCodigoProveedor(limitar(codigo, 8));
        tx.setMensajeProveedor(limitar(motivo, 500));
        tx.setIdProducto(datos.idProducto());
        tx.setIdServicio(datos.idServicio());
        tx.setProducto(limitar(datos.producto(), 200));
        tx.setServicio(limitar(datos.servicio(), 150));
        tx.setReferencia(datos.referencia());
        tx.setLeyendaProducto(limitar(datos.leyendaProducto(), 5000));
        transaccionRepository.saveAndFlush(tx);
        return new Reserva(tx, false);
    }

    /** Datos de la cuenta y del cliente que se imprimen en el ticket. */
    public record InfoTicket(String numeroCuenta, BigDecimal saldoDisponible, String nombreCliente) {
    }

    @Transactional(readOnly = true)
    public InfoTicket infoTicket(Integer cuentaId) {
        return cuentaRepository.findById(cuentaId)
                .map(c -> new InfoTicket(c.getNumeroCuenta(), c.getSaldo(),
                        String.join(" ", c.getCliente().getNombre(), c.getCliente().getApellidoPaterno())))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public Optional<Transaccion> buscarPorClave(String numeroCuenta, Integer clienteAutenticado,
                                                boolean ejecutivo, String clave) {
        Cuenta cuenta = cuentaRepository.findByNumeroCuenta(numeroCuenta)
                .orElseThrow(() -> new TransaccionException("La cuenta no existe", HttpStatus.NOT_FOUND));
        Integer clienteId = cuenta.getCliente().getId();
        if (!ejecutivo && (clienteAutenticado == null || !clienteAutenticado.equals(clienteId))) {
            throw new TransaccionException("No tiene autorización para operar esta cuenta", HttpStatus.FORBIDDEN);
        }
        return transaccionRepository.buscarPorClave(clienteId, clave);
    }

    @Transactional(readOnly = true)
    public Transaccion buscar(UUID id, Integer clienteAutenticado, boolean ejecutivo) {
        Transaccion tx = transaccionRepository.findById(id)
                .orElseThrow(() -> new TransaccionException("La transacción no existe", HttpStatus.NOT_FOUND));
        if (!ejecutivo && !tx.getClienteId().equals(clienteAutenticado)) {
            throw new TransaccionException("No tiene autorización para consultar esta transacción", HttpStatus.FORBIDDEN);
        }
        return tx;
    }

    private static String limitar(String value, int max) {
        if (value == null || value.length() <= max) return value;
        return value.substring(0, max);
    }
}
