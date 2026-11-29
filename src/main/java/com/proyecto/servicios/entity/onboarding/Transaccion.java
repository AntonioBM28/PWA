package com.proyecto.servicios.entity.onboarding;

import com.proyecto.servicios.enums.EstadoTransaccion;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "transacciones", schema = "onboarding",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_transacciones_cliente_idempotencia", columnNames = {"cliente_id", "clave_idempotencia"}),
                @UniqueConstraint(name = "uq_transacciones_upc", columnNames = "upc")
        })
@Getter
@Setter
public class Transaccion {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "cliente_id", nullable = false, updatable = false)
    private Integer clienteId;

    @Column(name = "cuenta_id", nullable = false, updatable = false)
    private Integer cuentaId;

    @Column(name = "clave_idempotencia", nullable = false, length = 64, updatable = false)
    private String claveIdempotencia;

    @Column(name = "huella_solicitud", nullable = false, length = 64, updatable = false)
    private String huellaSolicitud;

    @Column(name = "upc", nullable = false, length = 15, updatable = false)
    private String upc;

    @Column(name = "payload_cifrado", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String payloadCifrado;

    @Column(name = "random_proveedor", nullable = false, length = 32, updatable = false)
    private String randomProveedor;

    @Column(name = "monto", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal monto;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 20)
    private EstadoTransaccion estado;

    @Column(name = "codigo_proveedor", length = 8)
    private String codigoProveedor;

    @Column(name = "mensaje_proveedor", length = 500)
    private String mensajeProveedor;

    @Column(name = "id_tx", length = 32)
    private String idTx;

    @Column(name = "numero_autorizacion", length = 60)
    private String numeroAutorizacion;

    @Column(name = "pin", length = 250)
    private String pin;

    @Column(name = "folio", length = 250)
    private String folio;

    @Column(name = "leyenda", length = 5000)
    private String leyenda;

    // ----- Que se compro (para el historial; null en transacciones anteriores a V11) -----
    @Column(name = "id_producto", updatable = false)
    private Integer idProducto;

    @Column(name = "id_servicio", updatable = false)
    private Integer idServicio;

    @Column(name = "producto", length = 200, updatable = false)
    private String producto;

    @Column(name = "servicio", length = 150, updatable = false)
    private String servicio;

    /** Telefono o referencia enmascarada (solo los ultimos 4 caracteres visibles). */
    @Column(name = "referencia", length = 20, updatable = false)
    private String referencia;

    /** Leyenda del producto del catalogo al momento de comprar (se muestra en el ticket). */
    @Column(name = "leyenda_producto", length = 5000, updatable = false)
    private String leyendaProducto;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private OffsetDateTime fechaCreacion;

    @Column(name = "fecha_actualizacion", nullable = false)
    private OffsetDateTime fechaActualizacion;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        fechaCreacion = OffsetDateTime.now();
        fechaActualizacion = fechaCreacion;
    }

    @PreUpdate
    void onUpdate() {
        fechaActualizacion = OffsetDateTime.now();
    }
}
