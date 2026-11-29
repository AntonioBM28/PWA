package com.proyecto.servicios.service.transaccion;

import com.proyecto.servicios.enums.EstadoTransaccion;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Contenido del ticket que se envia al correo del cliente al terminar una compra: el mismo detalle
 * que el ticket de la app. Todos los valores que vienen de GestoPago o del usuario se escapan para
 * el HTML.
 */
final class TicketCorreo {

    private static final Locale MEXICO = Locale.forLanguageTag("es-MX");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", MEXICO);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss", MEXICO);

    private TicketCorreo() {
    }

    /** Datos del ticket. */
    record Datos(String id, EstadoTransaccion estado, OffsetDateTime fecha, BigDecimal monto, String producto,
                 String servicio, String imagenUrl, String referencia, String numeroCuenta, String nombreCliente,
                 BigDecimal saldoDisponible, String numeroAutorizacion, String folio, String codigoRespuesta,
                 String motivo, String upc, List<String> leyendas) {
    }

    private record Resultado(String titulo, String subtitulo, String color) {
    }

    private static Resultado resultado(EstadoTransaccion estado) {
        return switch (estado) {
            case APROBADA -> new Resultado("Operacion exitosa", "Tu pago se aplico correctamente", "#0b5c6b");
            case RECHAZADA -> new Resultado("Operacion rechazada", "No se realizo ningun cargo a tu cuenta", "#b3261e");
            case PENDIENTE, CONCILIACION -> new Resultado("Operacion en proceso",
                    "El monto esta retenido mientras se confirma con el proveedor", "#7a5900");
        };
    }

    static String asunto(Datos d) {
        return resultado(d.estado()).titulo() + " - " + valor(d.producto(), "Operacion con GestoPago")
                + " - Folio " + folioCorto(d.id());
    }

    /** Folio corto: primeros 8 caracteres del id, igual que en la app. */
    static String folioCorto(String id) {
        String limpio = id.replace("-", "").toUpperCase(MEXICO);
        return limpio.length() <= 8 ? limpio : limpio.substring(0, 8);
    }

    /** Filas del ticket (etiqueta, valor) en el mismo orden que la app. */
    static List<String[]> filas(Datos d, ZoneId zona) {
        OffsetDateTime fecha = d.fecha().atZoneSameInstant(zona).toOffsetDateTime();
        List<String[]> filas = new ArrayList<>();
        filas.add(new String[]{"Fecha", capitalizar(FECHA.format(fecha))});
        filas.add(new String[]{"Hora", HORA.format(fecha)});
        filas.add(new String[]{"Folio de operacion", folioCorto(d.id())});
        agregar(filas, "Referencia de operacion", d.upc());
        filas.add(new String[]{"Estado", estado(d.estado())});
        agregar(filas, "Codigo de respuesta", d.codigoRespuesta());
        filas.add(new String[]{"Autorizacion", valor(d.numeroAutorizacion(), "-")});
        agregar(filas, "Folio del proveedor", d.folio());
        agregar(filas, "Telefono o referencia", d.referencia());
        agregar(filas, "Titular", d.nombreCliente());
        agregar(filas, "Cuenta de cargo", d.numeroCuenta());
        filas.add(new String[]{"Importe de la operacion", moneda(d.monto())});
        filas.add(new String[]{"Cargo aplicado", moneda(d.estado() == EstadoTransaccion.RECHAZADA ? BigDecimal.ZERO : d.monto())});
        if (d.saldoDisponible() != null) {
            filas.add(new String[]{"Saldo disponible", moneda(d.saldoDisponible())});
        }
        return filas;
    }

    static String texto(Datos d, ZoneId zona) {
        Resultado r = resultado(d.estado());
        StringBuilder t = new StringBuilder()
                .append("PagosApp - Comprobante de operacion\n\n")
                .append(r.titulo()).append(": ").append(r.subtitulo()).append("\n")
                .append(valor(d.producto(), "Operacion con GestoPago"));
        if (d.servicio() != null) t.append(" (").append(d.servicio()).append(")");
        t.append("\n\n");
        if (d.estado() == EstadoTransaccion.RECHAZADA && d.motivo() != null) {
            t.append("Motivo del rechazo: ").append(d.motivo()).append("\n\n");
        }
        for (String[] fila : filas(d, zona)) {
            t.append(fila[0]).append(": ").append(fila[1]).append("\n");
        }
        for (String leyenda : d.leyendas()) {
            t.append("\nLeyenda:\n").append(leyenda).append("\n");
        }
        t.append("\nConserva este comprobante. Para cualquier aclaracion menciona tu folio de operacion.");
        return t.toString();
    }

    static String html(Datos d, ZoneId zona) {
        Resultado r = resultado(d.estado());
        StringBuilder h = new StringBuilder();
        h.append("<div style=\"font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#1b1b1b;"
                + "border:1px solid #e0e0e0;border-radius:12px;overflow:hidden\">");
        // Encabezado con el resultado y el monto
        h.append("<div style=\"background:").append(r.color()).append(";color:#ffffff;padding:24px;text-align:center\">")
                .append("<div style=\"font-size:13px;letter-spacing:1px\">PAGOSAPP</div>")
                .append("<h2 style=\"margin:8px 0 4px\">").append(e(r.titulo())).append("</h2>")
                .append("<div style=\"font-size:14px\">").append(e(r.subtitulo())).append("</div>")
                .append("<div style=\"font-size:34px;font-weight:bold;margin-top:12px;")
                .append(d.estado() == EstadoTransaccion.RECHAZADA ? "text-decoration:line-through;" : "")
                .append("\">").append(e(moneda(d.monto()))).append("</div></div>");
        h.append("<div style=\"padding:20px 24px\">");
        // Producto
        h.append("<table style=\"width:100%;border-collapse:collapse\"><tr>");
        if (d.imagenUrl() != null) {
            h.append("<td style=\"width:64px\"><img src=\"").append(e(d.imagenUrl()))
                    .append("\" alt=\"\" width=\"56\" height=\"56\" style=\"object-fit:contain\"></td>");
        }
        h.append("<td><div style=\"font-size:16px;font-weight:bold\">").append(e(valor(d.producto(), "Operacion con GestoPago")))
                .append("</div>");
        if (d.servicio() != null) {
            h.append("<div style=\"font-size:13px;color:#0b5c6b\">").append(e(d.servicio())).append("</div>");
        }
        h.append("</td></tr></table>");
        if (d.estado() == EstadoTransaccion.RECHAZADA && d.motivo() != null) {
            h.append("<div style=\"background:#fde7e9;color:#410e0b;border-radius:8px;padding:12px;margin-top:16px\">")
                    .append("<b>Motivo del rechazo</b><br>").append(e(d.motivo())).append("</div>");
        }
        // Datos de la operacion y del pago
        h.append("<table style=\"width:100%;border-collapse:collapse;margin-top:16px;font-size:14px\">");
        for (String[] fila : filas(d, zona)) {
            h.append("<tr><td style=\"padding:4px 0;color:#5f5f5f;border-bottom:1px dashed #e0e0e0\">").append(e(fila[0]))
                    .append("</td><td style=\"padding:4px 0;text-align:right;font-weight:bold;border-bottom:1px dashed #e0e0e0\">")
                    .append(e(fila[1])).append("</td></tr>");
        }
        h.append("</table>");
        for (String leyenda : d.leyendas()) {
            h.append("<div style=\"margin-top:16px;font-size:12px;color:#0b5c6b;letter-spacing:1px\">LEYENDA</div>")
                    .append("<div style=\"font-size:13px;color:#3f3f3f;white-space:pre-line\">").append(e(leyenda)).append("</div>");
        }
        h.append("<div style=\"margin-top:20px;font-size:12px;color:#5f5f5f;text-align:center\">")
                .append("Folio completo: ").append(e(d.id().toUpperCase(MEXICO))).append("<br>")
                .append("Conserva este comprobante. Para cualquier aclaracion menciona tu folio de operacion.")
                .append("</div></div></div>");
        return h.toString();
    }

    private static String estado(EstadoTransaccion estado) {
        return switch (estado) {
            case APROBADA -> "Aprobada";
            case RECHAZADA -> "Rechazada";
            case PENDIENTE -> "Pendiente";
            case CONCILIACION -> "Por confirmar";
        };
    }

    private static void agregar(List<String[]> filas, String etiqueta, String valor) {
        if (valor != null && !valor.isBlank()) filas.add(new String[]{etiqueta, valor});
    }

    private static String valor(String valor, String porDefecto) {
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }

    static String moneda(BigDecimal monto) {
        return NumberFormat.getCurrencyInstance(MEXICO).format(monto == null ? BigDecimal.ZERO : monto);
    }

    private static String capitalizar(String texto) {
        return texto.isEmpty() ? texto : Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    private static String e(String texto) {
        return HtmlUtils.htmlEscape(texto);
    }
}
