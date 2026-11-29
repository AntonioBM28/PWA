package com.proyecto.servicios.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Cifra los secretos de Google Authenticator antes de guardarlos (AES-256-GCM). No se puede usar
 * un hash porque el servidor necesita el secreto para calcular el codigo. La llave (32 bytes en
 * Base64) viene de onboarding.autenticador.llave y nunca se guarda en la base de datos.
 */
@Component
public class CifradorSecretos {

    private static final int BYTES_IV = 12;
    private static final int BITS_ETIQUETA = 128;

    private final SecretKeySpec llave;
    private final SecureRandom random = new SecureRandom();

    public CifradorSecretos(@Value("${onboarding.autenticador.llave}") String llaveBase64) {
        byte[] bytes = Base64.getDecoder().decode(llaveBase64.trim());
        if (bytes.length != 32) {
            throw new IllegalStateException("onboarding.autenticador.llave debe ser de 32 bytes en Base64");
        }
        this.llave = new SecretKeySpec(bytes, "AES");
    }

    public String cifrar(byte[] datos) {
        try {
            byte[] iv = new byte[BYTES_IV];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, llave, new GCMParameterSpec(BITS_ETIQUETA, iv));
            byte[] cifrado = cipher.doFinal(datos);
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + cifrado.length)
                    .put(iv).put(cifrado).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No fue posible cifrar el secreto", e);
        }
    }

    public byte[] descifrar(String textoCifrado) {
        try {
            byte[] todo = Base64.getDecoder().decode(textoCifrado);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, llave, new GCMParameterSpec(BITS_ETIQUETA, todo, 0, BYTES_IV));
            return cipher.doFinal(todo, BYTES_IV, todo.length - BYTES_IV);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("No fue posible descifrar el secreto", e);
        }
    }
}
