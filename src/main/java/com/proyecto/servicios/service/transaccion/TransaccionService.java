package com.proyecto.servicios.service.transaccion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.entity.mongo.CatProducto;
import com.proyecto.servicios.entity.onboarding.Transaccion;
import com.proyecto.servicios.enums.EstadoTransaccion;
import com.proyecto.servicios.exception.TransaccionException;
import com.proyecto.servicios.model.transaccion.CrearTransaccionRequest;
import com.proyecto.servicios.model.transaccion.DatosCompra;
import com.proyecto.servicios.model.transaccion.TransaccionResponse;
import com.proyecto.servicios.repositorys.mongo.CatProductoRepository;
import com.proyecto.servicios.service.Impl.ProductoServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Compras de productos y pagos de servicios del catalogo. La API de GestoPago para cobrar las
 * operaciones quedo obsoleta: la compra se valida completa (producto vigente, monto, destino o
 * referencia, cuenta propia y activa, saldo suficiente e idempotencia) y se registra RECHAZADA, sin
 * descontar saldo, porque no hay proveedor que la procese. El resultado incluye los datos del ticket.
 */
@Service
@Slf4j
public class TransaccionService {
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int CODIGO_EXITO = 0;
    static final int CODIGO_RECHAZO = 1;
    static final String CODIGO_NO_DISPONIBLE = "NO-DISP";
    static final String MOTIVO_NO_DISPONIBLE =
            "El proveedor del servicio no está disponible en este momento. No se realizó ningún cargo a tu cuenta";

    private final CatProductoRepository catalogo;
    private final TransaccionPersistenceService persistencia;
    private final ObjectMapper objectMapper;
    private final BigDecimal montoMinimo;
    private final BigDecimal montoMaximo;

    /** Imagenes de los servicios publicadas por GestoPago (para el ticket). */
    @Value("${gestopago.imagenes.url-base:" + ProductoServiceImpl.URL_IMAGENES_DEFAULT + "}")
    private String urlImagenes = ProductoServiceImpl.URL_IMAGENES_DEFAULT;

    public TransaccionService(CatProductoRepository catalogo,
                              TransaccionPersistenceService persistencia,
                              ObjectMapper objectMapper,
                              @Value("${onboarding.compras.monto-min:1.00}") BigDecimal montoMinimo,
                              @Value("${onboarding.compras.monto-max:100000.00}") BigDecimal montoMaximo) {
        this.catalogo = catalogo;
        this.persistencia = persistencia;
        this.objectMapper = objectMapper;
        this.montoMinimo = montoMinimo;
        this.montoMaximo = montoMaximo;
    }

    public TransaccionResponse comprar(String numeroCuenta, String idempotencyKey,
                                        CrearTransaccionRequest request, JwtAuthenticationToken auth) {
        validarClave(idempotencyKey);
        Integer clienteAutenticado = clienteId(auth);
        boolean ejecutivo = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_EJECUTIVO"));
        String huella = huella(numeroCuenta, request);

        // Las repeticiones idempotentes devuelven el resultado original aunque
        // el catálogo haya cambiado desde la primera solicitud.
        Optional<Transaccion> anterior = persistencia.buscarPorClave(numeroCuenta, clienteAutenticado, ejecutivo, idempotencyKey);
        if (anterior.isPresent()) {
            if (!anterior.get().getHuellaSolicitud().equals(huella)) {
                throw new TransaccionException("La clave de idempotencia ya se usó con otros datos", HttpStatus.CONFLICT);
            }
            return repetida(respuesta(anterior.get()));
        }

        CatProducto producto = validarCompra(request);
        var datos = new TransaccionPersistenceService.DatosOperacion(producto.getIdProducto(), producto.getIdServicio(),
                producto.getNombre(), producto.getServicio(),
                enmascarar(StringUtils.defaultIfBlank(request.getDestino(), request.getReferencia())),
                StringUtils.trimToNull(producto.getLeyenda()));
        var rechazo = persistencia.registrarRechazo(numeroCuenta, clienteAutenticado, ejecutivo, idempotencyKey,
                huella, crearReferencia(), request.getMonto(), datos, CODIGO_NO_DISPONIBLE, MOTIVO_NO_DISPONIBLE);
        log.info("Compra registrada sin cargo (proveedor no disponible): transaccion id={}", rechazo.transaccion().getId());
        TransaccionResponse ticket = respuesta(rechazo.transaccion());
        return rechazo.repetida() ? repetida(ticket) : ticket;
    }

    public TransaccionResponse consultar(UUID id, JwtAuthenticationToken auth) {
        boolean ejecutivo = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_EJECUTIVO"));
        return respuesta(persistencia.buscar(id, clienteId(auth), ejecutivo));
    }

    private void validarProductoYMonto(CatProducto producto, DatosCompra request) {
        if (producto.getTipoFront() == null || (producto.getTipoFront() != 1 && producto.getTipoFront() != 2)) {
            throw new TransaccionException("El tipo de producto requiere un flujo de pago especializado", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (producto.getTipoFront() == 1) {
            if (producto.getPrecio() == null || request.getMonto().compareTo(producto.getPrecio()) != 0) {
                throw new TransaccionException("El monto debe coincidir con el precio vigente del producto", HttpStatus.UNPROCESSABLE_ENTITY);
            }
        } else if (request.getMonto().compareTo(montoMinimo) < 0 || request.getMonto().compareTo(montoMaximo) > 0) {
            throw new TransaccionException("El monto está fuera del rango permitido", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        String tipoReferencia = StringUtils.defaultString(producto.getTipoReferencia()).toLowerCase();
        if (producto.getTipoFront() == 2 && (tipoReferencia.contains("b") || tipoReferencia.contains("c"))
                && StringUtils.isBlank(request.getReferencia())) {
            throw new TransaccionException("Falta la referencia requerida por el producto", HttpStatus.BAD_REQUEST);
        }
        if (producto.getTipoFront() == 1 && "a".equals(tipoReferencia)
                && (StringUtils.isBlank(request.getDestino()) || !request.getDestino().matches("^[0-9]{10}$"))) {
            throw new TransaccionException("El destino debe ser un teléfono de 10 dígitos", HttpStatus.BAD_REQUEST);
        }
        if (producto.getTipoFront() == 1 && StringUtils.isBlank(request.getDestino())) {
            throw new TransaccionException("El destino es obligatorio para este producto", HttpStatus.BAD_REQUEST);
        }
    }

    /** 5512345678 -> ******5678. En el historial solo se muestran los ultimos 4 caracteres. */
    static String enmascarar(String referencia) {
        String valor = StringUtils.trimToNull(referencia);
        if (valor == null) return null;
        int visibles = Math.min(4, valor.length());
        String oculto = "*".repeat(Math.min(16, valor.length() - visibles));
        return oculto + valor.substring(valor.length() - visibles);
    }

    static TransaccionResponse respuestaBase(Transaccion tx) {
        String mensaje = switch (tx.getEstado()) {
            case APROBADA -> "Operación aprobada";
            case RECHAZADA -> "Operación rechazada; no se realizó ningún cargo";
            case CONCILIACION, PENDIENTE -> "Operación pendiente de confirmación";
        };
        TransaccionResponse response = new TransaccionResponse();
        response.setCodigo(tx.getEstado() == EstadoTransaccion.RECHAZADA ? CODIGO_RECHAZO : CODIGO_EXITO);
        response.setMensaje(mensaje);
        response.setId(tx.getId());
        response.setEstado(tx.getEstado());
        response.setMonto(tx.getMonto());
        response.setCodigoProveedor(tx.getCodigoProveedor());
        response.setIdTx(tx.getIdTx());
        response.setNumeroAutorizacion(tx.getNumeroAutorizacion());
        response.setPin(tx.getPin());
        response.setFolio(tx.getFolio());
        response.setLeyenda(tx.getLeyenda());
        response.setLeyendaProducto(tx.getLeyendaProducto());
        response.setFechaCreacion(tx.getFechaCreacion());
        response.setIdProducto(tx.getIdProducto());
        response.setIdServicio(tx.getIdServicio());
        response.setProducto(tx.getProducto());
        response.setServicio(tx.getServicio());
        response.setReferencia(tx.getReferencia());
        response.setUpc(tx.getUpc());
        if (tx.getEstado() == EstadoTransaccion.RECHAZADA) response.setMotivo(tx.getMensajeProveedor());
        return response;
    }

    private static TransaccionResponse repetida(TransaccionResponse response) {
        response.setRepetida(true);
        return response;
    }

    /** Respuesta con los datos del ticket: imagen del servicio, cuenta enmascarada y saldo disponible. */
    private TransaccionResponse respuesta(Transaccion tx) {
        TransaccionResponse response = respuestaBase(tx);
        if (tx.getIdServicio() != null) response.setImagenUrl(urlImagenes + tx.getIdServicio() + ".png");
        if (tx.getCuentaId() != null) {
            TransaccionPersistenceService.InfoTicket info = persistencia.infoTicket(tx.getCuentaId());
            if (info != null) {
                response.setNumeroCuenta(enmascarar(info.numeroCuenta()));
                response.setSaldoDisponible(info.saldoDisponible());
                response.setNombreCliente(info.nombreCliente());
            }
        }
        return response;
    }

    /**
     * Valida que el producto exista en el catalogo vigente y que el monto, el destino y la
     * referencia sean correctos para ese producto. Se usa al confirmar con el NIP y al comprar.
     */
    public CatProducto validarCompra(DatosCompra request) {
        CatProducto producto = catalogo.findById(request.getIdProducto())
                .orElseThrow(() -> new TransaccionException("El producto no existe en el catálogo vigente", HttpStatus.UNPROCESSABLE_ENTITY));
        if (!request.getIdServicio().equals(producto.getIdServicio())) {
            throw new TransaccionException("El producto no corresponde al servicio indicado", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        validarProductoYMonto(producto, request);
        return producto;
    }

    public String huella(String cuenta, DatosCompra request) {
        try {
            Map<String, Object> canonical = new LinkedHashMap<>();
            canonical.put("cuenta", cuenta);
            canonical.put("idServicio", request.getIdServicio());
            canonical.put("idProducto", request.getIdProducto());
            canonical.put("destino", StringUtils.trimToEmpty(request.getDestino()));
            canonical.put("referencia", StringUtils.trimToEmpty(request.getReferencia()));
            canonical.put("monto", request.getMonto().stripTrailingZeros().toPlainString());
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(objectMapper.writeValueAsBytes(canonical)));
        } catch (Exception ex) {
            throw new IllegalStateException("No fue posible preparar la solicitud");
        }
    }

    private static void validarClave(String key) {
        if (key == null || !key.matches("^[A-Za-z0-9_-]{8,64}$")) {
            throw new TransaccionException("Idempotency-Key debe tener entre 8 y 64 caracteres válidos", HttpStatus.BAD_REQUEST);
        }
    }

    /** Referencia unica de 15 digitos de la operacion (se muestra en el ticket). */
    private static String crearReferencia() {
        return Long.toString(RANDOM.nextLong(100_000_000_000_000L, 999_999_999_999_999L));
    }

    private static Integer clienteId(JwtAuthenticationToken auth) {
        Object value = auth.getToken().getClaim("clienteId");
        return value instanceof Number n ? n.intValue() : null;
    }
}
