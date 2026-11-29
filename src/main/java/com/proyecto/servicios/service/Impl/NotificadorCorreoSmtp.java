package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.exception.CorreoNoEnviadoException;
import com.proyecto.servicios.service.NotificadorCorreo;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

/** Envia los correos por SMTP (Gmail con contrasena de aplicacion). Es el proveedor por defecto. */
@Service
@ConditionalOnProperty(name = "onboarding.correo.proveedor", havingValue = "smtp", matchIfMissing = true)
@Slf4j
public class NotificadorCorreoSmtp implements NotificadorCorreo {

    private final JavaMailSender mailSender;
    private final String remitente;
    private final String nombreRemitente;

    public NotificadorCorreoSmtp(JavaMailSender mailSender,
                                 @Value("${spring.mail.username}") String remitente,
                                 @Value("${onboarding.correo.nombre-remitente}") String nombreRemitente) {
        this.mailSender = mailSender;
        this.remitente = remitente;
        this.nombreRemitente = nombreRemitente;
    }

    @Override
    public void enviar(String para, String asunto, String texto, String html) {
        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensaje, true, StandardCharsets.UTF_8.name());
            helper.setFrom(remitente, nombreRemitente);
            helper.setTo(para);
            helper.setSubject(asunto);
            helper.setText(texto, html);
            mailSender.send(mensaje);
        } catch (MessagingException | MailException | UnsupportedEncodingException e) {
            // Sin el detalle: puede incluir el servidor SMTP o el correo del usuario
            Throwable raiz = e;
            while (raiz.getCause() != null && raiz.getCause() != raiz) {
                raiz = raiz.getCause();
            }
            log.error("No se pudo enviar el correo por SMTP: {} (causa raiz: {})", e.getClass().getSimpleName(),
                    raiz.getClass().getSimpleName());
            throw new CorreoNoEnviadoException();
        }
    }
}
