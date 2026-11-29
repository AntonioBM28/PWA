package com.proyecto.servicios.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.OptionalLong;

/**
 * Codigos de un solo uso basados en tiempo (TOTP, RFC 6238), compatibles con Google Authenticator:
 * HMAC-SHA1, 6 digitos y periodos de 30 segundos. El servidor y la app calculan el mismo codigo con
 * el mismo secreto y la hora; no hay comunicacion con Google.
 */
public final class Totp {

    public static final int PERIODO_SEGUNDOS = 30;
    public static final int DIGITOS = 6;
    /** Periodos aceptados antes y despues del actual, por si el reloj del celular esta desfasado. */
    public static final int VENTANA = 1;
    private static final int BYTES_SECRETO = 20;
    private static final String ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Totp() {
    }

    public static byte[] nuevoSecreto(SecureRandom random) {
        byte[] secreto = new byte[BYTES_SECRETO];
        random.nextBytes(secreto);
        return secreto;
    }

    /** Periodo de 30 segundos al que pertenece un instante. */
    public static long paso(Instant instante) {
        return Math.floorDiv(instante.getEpochSecond(), PERIODO_SEGUNDOS);
    }

    /** Codigo de 6 digitos para un periodo (RFC 4226: HMAC-SHA1 con truncamiento dinamico). */
    public static String codigo(byte[] secreto, long paso) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secreto, "HmacSHA1"));
            byte[] hash = mac.doFinal(java.nio.ByteBuffer.allocate(8).putLong(paso).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binario = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            return String.format("%0" + DIGITOS + "d", binario % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA1 no esta disponible", e);
        }
    }

    /**
     * Busca el codigo en el periodo actual y en los vecinos de la ventana. Devuelve el periodo que
     * coincidio (para impedir que se reutilice) o vacio si no coincide.
     */
    public static OptionalLong verificar(byte[] secreto, String codigo, Instant ahora) {
        if (codigo == null || !codigo.matches("^[0-9]{" + DIGITOS + "}$")) {
            return OptionalLong.empty();
        }
        long actual = paso(ahora);
        for (long paso = actual - VENTANA; paso <= actual + VENTANA; paso++) {
            // Comparacion en tiempo constante
            if (MessageDigest.isEqual(codigo(secreto, paso).getBytes(StandardCharsets.US_ASCII),
                    codigo.getBytes(StandardCharsets.US_ASCII))) {
                return OptionalLong.of(paso);
            }
        }
        return OptionalLong.empty();
    }

    /** URI que Google Authenticator lee del codigo QR. */
    public static String uri(String emisor, String cuenta, String secretoBase32) {
        String etiqueta = codificar(emisor) + ":" + codificar(cuenta);
        return "otpauth://totp/" + etiqueta + "?secret=" + secretoBase32 + "&issuer=" + codificar(emisor)
                + "&algorithm=SHA1&digits=" + DIGITOS + "&period=" + PERIODO_SEGUNDOS;
    }

    private static String codificar(String texto) {
        return URLEncoder.encode(texto, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** Base32 (RFC 4648) sin relleno: el formato que usa Google Authenticator para la clave. */
    public static String base32(byte[] datos) {
        StringBuilder salida = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : datos) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                salida.append(ALFABETO.charAt((buffer >> (bits - 5)) & 0x1f));
                bits -= 5;
            }
        }
        if (bits > 0) {
            salida.append(ALFABETO.charAt((buffer << (5 - bits)) & 0x1f));
        }
        return salida.toString();
    }

    public static byte[] deBase32(String texto) {
        String limpio = texto.replace("=", "").replace(" ", "").toUpperCase();
        java.io.ByteArrayOutputStream salida = new java.io.ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (char c : limpio.toCharArray()) {
            int valor = ALFABETO.indexOf(c);
            if (valor < 0) {
                throw new IllegalArgumentException("Caracter Base32 invalido");
            }
            buffer = (buffer << 5) | valor;
            bits += 5;
            if (bits >= 8) {
                salida.write((buffer >> (bits - 8)) & 0xff);
                bits -= 8;
            }
        }
        return salida.toByteArray();
    }
}
