package com.proyecto.servicios.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TotpTest {

    /** Secreto de los vectores de prueba del RFC 6238 (SHA1). */
    private static final byte[] SECRETO_RFC = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void vectoresOficialesDelRfc6238_ultimos6Digitos() {
        // RFC 6238, Apendice B (8 digitos): 94287082, 07081804, 14050471, 89005924, 69279037
        assertEquals("287082", Totp.codigo(SECRETO_RFC, Totp.paso(Instant.ofEpochSecond(59))));
        assertEquals("081804", Totp.codigo(SECRETO_RFC, Totp.paso(Instant.ofEpochSecond(1111111109))));
        assertEquals("050471", Totp.codigo(SECRETO_RFC, Totp.paso(Instant.ofEpochSecond(1111111111))));
        assertEquals("005924", Totp.codigo(SECRETO_RFC, Totp.paso(Instant.ofEpochSecond(1234567890))));
        assertEquals("279037", Totp.codigo(SECRETO_RFC, Totp.paso(Instant.ofEpochSecond(2000000000))));
    }

    @Test
    void verificar_aceptaElPeriodoActualYLosVecinos_yDevuelveElPeriodo() {
        Instant ahora = Instant.ofEpochSecond(1111111109);
        long paso = Totp.paso(ahora);

        assertEquals(paso, Totp.verificar(SECRETO_RFC, Totp.codigo(SECRETO_RFC, paso), ahora).getAsLong());
        assertEquals(paso - 1, Totp.verificar(SECRETO_RFC, Totp.codigo(SECRETO_RFC, paso - 1), ahora).getAsLong());
        assertEquals(paso + 1, Totp.verificar(SECRETO_RFC, Totp.codigo(SECRETO_RFC, paso + 1), ahora).getAsLong());
        assertTrue(Totp.verificar(SECRETO_RFC, Totp.codigo(SECRETO_RFC, paso - 2), ahora).isEmpty());
        assertTrue(Totp.verificar(SECRETO_RFC, "12345", ahora).isEmpty());
        assertTrue(Totp.verificar(SECRETO_RFC, "abcdef", ahora).isEmpty());
        assertTrue(Totp.verificar(SECRETO_RFC, null, ahora).isEmpty());
    }

    @Test
    void base32_idaYVuelta_yVectorDelRfc4648() {
        assertEquals("MZXW6YTBOI", Totp.base32("foobar".getBytes(StandardCharsets.US_ASCII)));
        byte[] secreto = Totp.nuevoSecreto(new SecureRandom());
        assertEquals(20, secreto.length);
        assertArrayEquals(secreto, Totp.deBase32(Totp.base32(secreto)));
        assertArrayEquals(secreto, Totp.deBase32(Totp.base32(secreto).toLowerCase()));
        assertThrows(IllegalArgumentException.class, () -> Totp.deBase32("0189"));
    }

    @Test
    void uri_paraElCodigoQr() {
        String uri = Totp.uri("PagosApp", "jose@mail.com", "MZXW6YTBOI");
        assertEquals("otpauth://totp/PagosApp:jose%40mail.com?secret=MZXW6YTBOI&issuer=PagosApp"
                + "&algorithm=SHA1&digits=6&period=30", uri);
    }

    @Test
    void cifrador_idaYVuelta_conIvAleatorio_yValidaLaLlave() {
        CifradorSecretos cifrador = new CifradorSecretos(Base64.getEncoder().encodeToString(new byte[32]));
        byte[] secreto = Totp.nuevoSecreto(new SecureRandom());

        String a = cifrador.cifrar(secreto);
        String b = cifrador.cifrar(secreto);

        assertNotEquals(a, b);
        assertArrayEquals(secreto, cifrador.descifrar(a));
        assertThrows(IllegalStateException.class, () -> cifrador.descifrar(a.substring(0, a.length() - 4) + "AAAA"));
        assertThrows(IllegalStateException.class, () -> new CifradorSecretos(Base64.getEncoder().encodeToString(new byte[16])));
    }
}
