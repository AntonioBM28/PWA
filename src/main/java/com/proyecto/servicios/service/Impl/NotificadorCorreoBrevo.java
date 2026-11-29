package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.exception.CorreoNoEnviadoException;
import com.proyecto.servicios.service.NotificadorCorreo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Envia los correos con la API HTTPS de Brevo. Se usa donde el SMTP esta bloqueado (el plan
 * gratuito de Render bloquea los puertos 25, 465 y 587). Se activa con onboarding.correo.proveedor=brevo.
 */
@Service
@Slf4j
@ConditionalOnProperty(name = "onboarding.correo.proveedor", havingValue = "brevo")
public class NotificadorCorreoBrevo implements NotificadorCorreo {

    static final String URL = "https://api.brevo.com/v3/smtp/email";

    private final RestClient client;
    private final String remitente;
    private final String nombreRemitente;

    @Autowired
    public NotificadorCorreoBrevo(@Value("${onboarding.correo.brevo.api-key}") String apiKey,
                                  @Value("${spring.mail.username}") String remitente,
                                  @Value("${onboarding.correo.nombre-remitente}") String nombreRemitente) {
        this(RestClient.builder().requestFactory(conTiempoLimite()), apiKey, remitente, nombreRemitente);
    }

    /** Para pruebas: recibe el builder (por ejemplo, ligado a un servidor simulado). */
    NotificadorCorreoBrevo(RestClient.Builder builder, String apiKey, String remitente, String nombreRemitente) {
        this.client = builder
                .defaultHeader("api-key", apiKey)
                .defaultHeader("accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
        this.remitente = remitente;
        this.nombreRemitente = nombreRemitente;
    }

    private static SimpleClientHttpRequestFactory conTiempoLimite() {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(5));
        fabrica.setReadTimeout(Duration.ofSeconds(10));
        return fabrica;
    }

    @Override
    public void enviar(String para, String asunto, String texto, String html) {
        Map<String, Object> cuerpo = Map.of(
                "sender", Map.of("name", nombreRemitente, "email", remitente),
                "to", List.of(Map.of("email", para)),
                "subject", asunto,
                "textContent", texto,
                "htmlContent", html);
        try {
            client.post().uri(URL).contentType(MediaType.APPLICATION_JSON).body(cuerpo).retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            // Sin el detalle: puede incluir el correo del usuario o datos de la cuenta de Brevo
            log.error("No se pudo enviar el correo por Brevo: {}", e.getClass().getSimpleName());
            throw new CorreoNoEnviadoException();
        }
    }
}
