package com.fantasy.lnb.feature.estadisticas;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fantasy.lnb.feature.mercado.dto.JugadorStatsResumenDto;

import java.util.List;
import java.util.Optional;

@Repository
public interface EstadisticaPartidoRepository
                extends JpaRepository<EstadisticaPartido, Long> {

        /**
         * Clave para la regla del primer partido cronológico:
         * antes de persistir, verificamos si ya existe una estadística
         * para este jugador en esta jornada. Si existe, la ignoramos.
         */
        boolean existsByJugadorReal_IdAndJornada_Id(Long jugadorRealId, Long jornadaId);

        /**
         * Útil para el algoritmo de variación de precios (Módulo 3):
         * recupera las últimas N estadísticas de un jugador ordenadas
         * por fecha para calcular el promedio móvil de 3 partidos.
         */
        Optional<EstadisticaPartido> findTopByJugadorReal_IdOrderByFechaPartidoDesc(
                        Long jugadorRealId);

        /**
         * Verifica si ya existe al menos un jugador del equipo dado
         * con estadísticas persistidas en esta jornada.
         * Clave para la regla del fixture asimétrico.
         */
        @Query("""
                        SELECT COUNT(e) > 0
                        FROM EstadisticaPartido e
                        WHERE e.jugadorReal.equipoReal.id = :equipoId
                        AND   e.jornada.id                = :jornadaId
                        """)
        boolean existsByEquipoRealIdAndJornadaId(
                        @Param("equipoId") Long equipoId,
                        @Param("jornadaId") Long jornadaId);

        Optional<EstadisticaPartido> findByJugadorReal_IdAndJornada_Id(
                        Long jugadorRealId,
                        Long jornadaId);

        List<EstadisticaPartido> findByJugadorReal_Id(Long jugadorRealId);

        List<EstadisticaPartido> findByJornada_Id(Long jornadaId);

        List<EstadisticaPartido> findByJornada_IdIn(java.util.Collection<Long> jornadaIds);

        List<EstadisticaPartido> findByGesPartidoId(String gesPartidoId);

        void deleteByGesPartidoId(String gesPartidoId);

        // ── Queries para la vista de Líderes ────────────────────────────────────────
        // Cada query devuelve Object[] con [jugadorRealId, promedio, partidosJugados]
        // Usamos JPQL con proyección manual para evitar crear una entidad extra.

        @Query("""
                        SELECT
                                e.jugadorReal.id,
                                AVG(e.puntos),
                                COUNT(e.id)
                        FROM EstadisticaPartido e
                        GROUP BY e.jugadorReal.id
                        ORDER BY AVG(e.puntos) DESC
                        """)
        List<Object[]> findLideresPuntos(Pageable pageable);

        @Query("""
                        SELECT
                                e.jugadorReal.id,
                                AVG(e.rebotesDefensivos + e.rebotesOfensivos),
                                COUNT(e.id)
                        FROM EstadisticaPartido e
                        GROUP BY e.jugadorReal.id
                        ORDER BY AVG(e.rebotesDefensivos + e.rebotesOfensivos) DESC
                        """)
        List<Object[]> findLideresRebotes(Pageable pageable);

        @Query("""
                        SELECT
                                e.jugadorReal.id,
                                AVG(e.asistencias),
                                COUNT(e.id)
                        FROM EstadisticaPartido e
                        GROUP BY e.jugadorReal.id
                        ORDER BY AVG(e.asistencias) DESC
                        """)
        List<Object[]> findLideresAsistencias(Pageable pageable);

        @Query("""
                        SELECT
                                e.jugadorReal.id,
                                AVG(e.recuperaciones),
                                COUNT(e.id)
                        FROM EstadisticaPartido e
                        GROUP BY e.jugadorReal.id
                        ORDER BY AVG(e.recuperaciones) DESC
                        """)
        List<Object[]> findLideresRobos(Pageable pageable);

        @Query("""
                        SELECT
                                e.jugadorReal.id,
                                AVG(e.taponesRealizados),
                                COUNT(e.id)
                        FROM EstadisticaPartido e
                        GROUP BY e.jugadorReal.id
                        ORDER BY AVG(e.taponesRealizados) DESC
                        """)
        List<Object[]> findLideresTapones(Pageable pageable);

        @Query("""
                        SELECT
                                e.jugadorReal.id,
                                AVG(e.puntajeFantasyCalculado),
                                COUNT(e.id)
                        FROM EstadisticaPartido e
                        GROUP BY e.jugadorReal.id
                        ORDER BY AVG(e.puntajeFantasyCalculado) DESC
                        """)
        List<Object[]> findLideresPuntajeFantasy(Pageable pageable);

        @Query("SELECT new com.fantasy.lnb.feature.mercado.dto.JugadorStatsResumenDto(" +
                        "e.jugadorReal.id, AVG(e.puntos), AVG(e.rebotesDefensivos), AVG(e.rebotesOfensivos), " +
                        "AVG(e.asistencias), AVG(e.recuperaciones), AVG(e.perdidas), " +
                        "AVG(e.taponesRealizados), AVG(e.taponesRecibidos), " +
                        "AVG(e.faltasCometidas), AVG(e.faltasRecibidas), " +
                        "AVG(e.tirosCampoFallados), AVG(e.tirosLibresFallados), " +
                        "AVG(e.puntajeFantasyCalculado), CAST(COUNT(e) AS int)) " +
                        "FROM EstadisticaPartido e " +
                        "WHERE e.jugadorReal.id = :jugadorId " +
                        "GROUP BY e.jugadorReal.id")
        Optional<JugadorStatsResumenDto> findPromediosByJugadorId(@Param("jugadorId") Long jugadorId);

        /**
         * Promedios por jugador hasta la jornada indicada (inclusive), para la exportación
         * de estadísticas por jornada. Cada fila: [jugadorId, promedioFantasy,
         * promedioValoracion, partidosJugados]. La valoración usa la misma fórmula que
         * EstadisticasJornadaService.valoracion().
         */
        @Query("""
                        SELECT e.jugadorReal.id,
                               AVG(e.puntajeFantasyCalculado),
                               AVG(1.0 * (e.puntos + e.rebotesDefensivos + e.rebotesOfensivos
                                    + e.asistencias + e.recuperaciones + e.taponesRealizados
                                    + e.faltasRecibidas - e.perdidas - e.taponesRecibidos
                                    - e.faltasCometidas - e.tirosCampoFallados - e.tirosLibresFallados)),
                               COUNT(e)
                        FROM EstadisticaPartido e
                        WHERE e.jornada.numero <= :numero
                        GROUP BY e.jugadorReal.id
                        """)
        List<Object[]> findPromediosHastaJornada(@Param("numero") Integer numero);
}