package com.fantasy.lnb.feature.estadisticas;

import com.fantasy.lnb.feature.estadisticas.dto.JugadorJornadaStatsDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/jornadas")
@RequiredArgsConstructor
public class EstadisticasJornadaController {

    private final EstadisticasJornadaService estadisticasJornadaService;

    /**
     * GET /api/jornadas/{id}/estadisticas-jugadores
     * Todos los jugadores con precio actual, valoración y puntos fantasy de la jornada
     * y promedios hasta esa jornada. Público (cubierto por /api/jornadas/** en SecurityConfig),
     * solo lectura.
     */
    @GetMapping("/{id}/estadisticas-jugadores")
    public ResponseEntity<List<JugadorJornadaStatsDto>> estadisticasJugadores(@PathVariable Long id) {
        return ResponseEntity.ok(estadisticasJornadaService.estadisticasJugadores(id));
    }
}
