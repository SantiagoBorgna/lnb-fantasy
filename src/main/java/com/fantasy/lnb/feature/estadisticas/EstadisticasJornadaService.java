package com.fantasy.lnb.feature.estadisticas;

import com.fantasy.lnb.feature.estadisticas.dto.JugadorJornadaStatsDto;
import com.fantasy.lnb.feature.jornada.Jornada;
import com.fantasy.lnb.feature.jornada.JornadaRepository;
import com.fantasy.lnb.feature.mercado.JugadorReal;
import com.fantasy.lnb.feature.mercado.JugadorRealRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Exportación pública de estadísticas por jornada (precio, valoración y puntos fantasy).
 * La consume la planilla de Google Sheets que se comparte con cuentas de estadísticas.
 */
@Service
@RequiredArgsConstructor
public class EstadisticasJornadaService {

    private final JornadaRepository jornadaRepository;
    private final JugadorRealRepository jugadorRealRepository;
    private final EstadisticaPartidoRepository estadisticaRepository;

    @Transactional(readOnly = true)
    public List<JugadorJornadaStatsDto> estadisticasJugadores(Long jornadaId) {
        Jornada jornada = jornadaRepository.findById(jornadaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Jornada no encontrada"));

        // Una estadística por jugador y jornada (regla del primer partido cronológico)
        Map<Long, EstadisticaPartido> deLaJornada = new HashMap<>();
        for (EstadisticaPartido e : estadisticaRepository.findByJornada_Id(jornadaId)) {
            deLaJornada.putIfAbsent(e.getJugadorReal().getId(), e);
        }

        Map<Long, Object[]> promedios = new HashMap<>();
        for (Object[] fila : estadisticaRepository.findPromediosHastaJornada(jornada.getNumero())) {
            promedios.put((Long) fila[0], fila);
        }

        return jugadorRealRepository.findAllConEquipo().stream()
                .map(j -> armarFila(j, deLaJornada.get(j.getId()), promedios.get(j.getId())))
                .sorted(Comparator.comparing(JugadorJornadaStatsDto::getEquipoNombre)
                        .thenComparing(JugadorJornadaStatsDto::getNombreCompleto))
                .toList();
    }

    private JugadorJornadaStatsDto armarFila(JugadorReal j, EstadisticaPartido e, Object[] prom) {
        return JugadorJornadaStatsDto.builder()
                .jugadorId(j.getId())
                .nombreCompleto(j.getNombreCompleto())
                .posicion(j.getPosicion() != null ? j.getPosicion().name() : null)
                .estado(j.getEstado() != null ? j.getEstado().name() : null)
                .equipoId(j.getEquipoReal().getId())
                .equipoNombre(j.getEquipoReal().getNombre())
                .equipoSigla(j.getEquipoReal().getSigla())
                .colorPrincipal(j.getEquipoReal().getColorPrincipal())
                .colorSecundario(j.getEquipoReal().getColorSecundario())
                .precio(j.getValorMercadoActual())
                .valoracionJornada(e != null ? valoracion(e) : null)
                .puntosFantasyJornada(e != null ? redondear(e.getPuntajeFantasyCalculado()) : null)
                .puntosFantasyPromedio(prom != null ? redondear((Double) prom[1]) : null)
                .valoracionPromedio(prom != null ? redondear((Double) prom[2]) : null)
                .partidosJugados(prom != null ? ((Long) prom[3]).intValue() : 0)
                .build();
    }

    /**
     * Valoración estándar: PTS + RD + RO + AST + REC + TAP + FR
     * − PER − TAP recibidos − FC − TC fallados − TL fallados.
     */
    static int valoracion(EstadisticaPartido e) {
        return n(e.getPuntos()) + n(e.getRebotesDefensivos()) + n(e.getRebotesOfensivos())
                + n(e.getAsistencias()) + n(e.getRecuperaciones()) + n(e.getTaponesRealizados())
                + n(e.getFaltasRecibidas())
                - n(e.getPerdidas()) - n(e.getTaponesRecibidos()) - n(e.getFaltasCometidas())
                - n(e.getTirosCampoFallados()) - n(e.getTirosLibresFallados());
    }

    private static int n(Integer v) {
        return v != null ? v : 0;
    }

    private static Double redondear(Double v) {
        return v == null ? null : Math.round(v * 100.0) / 100.0;
    }
}
