package com.fantasy.lnb.feature.estadisticas.dto;

import lombok.Builder;
import lombok.Data;

/**
 * Fila de GET /api/jornadas/{id}/estadisticas-jugadores: precio actual, valoración y
 * puntos fantasy de la jornada, y promedios de la temporada hasta esa jornada.
 * Los campos "Jornada" son null si el jugador no jugó esa jornada.
 */
@Data
@Builder
public class JugadorJornadaStatsDto {
    private Long jugadorId;
    private String nombreCompleto;
    private String posicion;
    private String estado;
    private Long equipoId;
    private String equipoNombre;
    private String equipoSigla;
    private String colorPrincipal;
    private String colorSecundario;

    private Double precio;

    private Integer valoracionJornada;
    private Double puntosFantasyJornada;

    private Double valoracionPromedio;
    private Double puntosFantasyPromedio;
    private Integer partidosJugados;
}
