package com.fantasy.lnb.feature.estadisticas;

import com.fantasy.lnb.config.LigaConfig;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Simula la aplicación web de Apps Script: el POST responde 302 y el resultado se lee
 * con un GET a la URL de la redirección.
 */
class PlanillaEstadisticasServiceTest {

    private static final LigaConfig LAB = new LigaConfig(
            "liga-argentina", "Liga Argentina", "laligaargentina", "https://www.laliganacional.com.ar");

    private HttpServer server;
    private String base;
    private final AtomicReference<String> cuerpoRecibido = new AtomicReference<>();
    private final AtomicReference<String> resultado = new AtomicReference<>();

    @BeforeEach
    void levantar() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/exec", ex -> {
            cuerpoRecibido.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.getResponseHeaders().add("Location", base + "/echo");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/echo", ex -> {
            byte[] body = ("GET".equals(ex.getRequestMethod()) ? resultado.get() : "{\"ok\":false,\"error\":\"metodo\"}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void bajar() {
        server.stop(0);
    }

    @Test
    void mandaTokenYLigaYSigueLaRedireccion() {
        resultado.set("{\"ok\":true,\"hoja\":\"LAB precio/valoracion/pts fantasy\",\"jornada\":7,\"jugadores\":434}");

        String mensaje = new PlanillaEstadisticasService(base + "/exec", "secreto", LAB).actualizar();

        assertThat(cuerpoRecibido.get()).contains("\"token\":\"secreto\"").contains("\"liga\":\"liga-argentina\"");
        assertThat(mensaje).isEqualTo("Hoja 'LAB precio/valoracion/pts fantasy' actualizada con la jornada 7 (434 jugadores).");
    }

    @Test
    void errorDeLaPlanillaLlegaAlAdmin() {
        resultado.set("{\"ok\":false,\"error\":\"Token inválido\"}");

        assertThatThrownBy(() -> new PlanillaEstadisticasService(base + "/exec", "otro", LAB).actualizar())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("La planilla no se actualizó: Token inválido");
    }

    @Test
    void sinJornadasFinalizadas() {
        resultado.set("{\"ok\":true,\"hoja\":\"LAB precio/valoracion/pts fantasy\",\"jornada\":null,\"jugadores\":0}");

        assertThat(new PlanillaEstadisticasService(base + "/exec", "secreto", LAB).actualizar())
                .contains("todavía no hay jornadas finalizadas");
    }

    @Test
    void sinConfigurarAvisaQueFaltan() {
        assertThatThrownBy(() -> new PlanillaEstadisticasService("", "", LAB).actualizar())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PLANILLA_URL");
    }

    @Test
    void respuestaQueNoEsJson() {
        resultado.set("<html>Google</html>");

        assertThatThrownBy(() -> new PlanillaEstadisticasService(base + "/exec", "secreto", LAB).actualizar())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("URL /exec");
    }
}
