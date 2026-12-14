package com.fantasy.lnb.feature.estadisticas;

import com.fantasy.lnb.config.LigaConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Pide a la planilla de Google Sheets (Apps Script publicado como aplicación web) que
 * rehaga la hoja de esta liga con su última jornada finalizada. La planilla después lee
 * los datos de GET /api/jornadas/{id}/estadisticas-jugadores.
 *
 * Variables: PLANILLA_URL (la URL /exec de la aplicación web) y PLANILLA_TOKEN (el que
 * genera configurarBotonAdmin en el script). Ver tools/google-sheets/EstadisticasJornada.gs.
 */
@Slf4j
@Service
public class PlanillaEstadisticasService {

    // Apps Script responde a un POST con un 302 a la URL que tiene el resultado
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String url;
    private final String token;
    private final LigaConfig ligaConfig;

    public PlanillaEstadisticasService(
            @Value("${PLANILLA_URL:}") String url,
            @Value("${PLANILLA_TOKEN:}") String token,
            LigaConfig ligaConfig) {
        this.url = url == null ? "" : url.trim();
        this.token = token == null ? "" : token.trim();
        this.ligaConfig = ligaConfig;
    }

    /** Actualiza la hoja de esta liga y devuelve el mensaje para el admin. */
    public String actualizar() {
        if (url.isBlank() || token.isBlank()) {
            throw new IllegalStateException(
                    "Falta configurar PLANILLA_URL y PLANILLA_TOKEN en el servidor de la " + ligaConfig.getNombre() + ".");
        }

        JsonNode resultado;
        try {
            String cuerpo = JSON.writeValueAsString(Map.of("token", token, "liga", ligaConfig.getId()));
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(120))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                    .build();
            HttpResponse<String> respuesta = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() != 200) {
                log.error("[PLANILLA] HTTP {} al actualizar: {}", respuesta.statusCode(), recortar(respuesta.body()));
                throw new IllegalStateException("La planilla respondió HTTP " + respuesta.statusCode() + ".");
            }
            resultado = JSON.readTree(respuesta.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpió la actualización de la planilla.");
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            // Si la URL no es la de /exec o la implementación no es pública, Google devuelve HTML
            log.error("[PLANILLA] Error al actualizar: {}", e.getMessage(), e);
            throw new IllegalStateException(
                    "No se pudo hablar con la planilla. Revisá que PLANILLA_URL sea la URL /exec de la aplicación web.");
        }

        if (!resultado.path("ok").asBoolean(false)) {
            String error = resultado.path("error").asText("error desconocido");
            log.error("[PLANILLA] La planilla rechazó el pedido: {}", error);
            throw new IllegalStateException("La planilla no se actualizó: " + error);
        }

        String hoja = resultado.path("hoja").asText(ligaConfig.getNombre());
        if (resultado.path("jornada").isNull() || resultado.path("jornada").isMissingNode()) {
            return "La hoja '" + hoja + "' no se cambió: todavía no hay jornadas finalizadas.";
        }
        log.info("[PLANILLA] Hoja '{}' actualizada con la jornada {}", hoja, resultado.path("jornada").asInt());
        return "Hoja '" + hoja + "' actualizada con la jornada " + resultado.path("jornada").asInt()
                + " (" + resultado.path("jugadores").asInt() + " jugadores).";
    }

    private static String recortar(String texto) {
        return texto == null ? "" : texto.substring(0, Math.min(texto.length(), 300));
    }
}
