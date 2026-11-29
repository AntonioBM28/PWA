package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.exception.CorreoNoEnviadoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NotificadorCorreoBrevoTest {

    private MockRestServiceServer servidor;
    private NotificadorCorreoBrevo notificador;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        notificador = new NotificadorCorreoBrevo(builder, "llave-prueba", "remitente@gmail.com", "PagosApp");
    }

    @Test
    void enviaConLaApiDeBrevo() {
        servidor.expect(requestTo(NotificadorCorreoBrevo.URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "llave-prueba"))
                .andExpect(jsonPath("$.sender.email").value("remitente@gmail.com"))
                .andExpect(jsonPath("$.sender.name").value("PagosApp"))
                .andExpect(jsonPath("$.to[0].email").value("cliente@mail.com"))
                .andExpect(jsonPath("$.subject").value("Asunto"))
                .andExpect(jsonPath("$.textContent").value("Texto"))
                .andExpect(jsonPath("$.htmlContent").value("<p>Html</p>"))
                .andRespond(withSuccess("{\"messageId\":\"x\"}", MediaType.APPLICATION_JSON));

        notificador.enviar("cliente@mail.com", "Asunto", "Texto", "<p>Html</p>");

        servidor.verify();
    }

    @Test
    void siBrevoFalla_lanzaCorreoNoEnviado() {
        servidor.expect(requestTo(NotificadorCorreoBrevo.URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThrows(CorreoNoEnviadoException.class,
                () -> notificador.enviar("cliente@mail.com", "Asunto", "Texto", "<p>Html</p>"));
    }
}
